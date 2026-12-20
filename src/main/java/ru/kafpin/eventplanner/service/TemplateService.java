package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.template.CreateTemplateRequestDto;
import ru.kafpin.eventplanner.dto.template.TemplateResponseDto;
import ru.kafpin.eventplanner.dto.template.TemplateVisibility;
import ru.kafpin.eventplanner.dto.template.TemplateDraftDto;
import ru.kafpin.eventplanner.entity.EventTemplate;
import ru.kafpin.eventplanner.entity.TemplateItem;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.Role;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.EventMemberRepository;
import ru.kafpin.eventplanner.repository.EventTemplateRepository;
import ru.kafpin.eventplanner.repository.TaskRepository;
import ru.kafpin.eventplanner.repository.EventTypeRepository;
import ru.kafpin.eventplanner.repository.TaskCategoryRepository;
import ru.kafpin.eventplanner.repository.UnitOfMeasureRepository;

import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TemplateService {

    private final EventTemplateRepository templateRepository;
    private final EventMemberRepository memberRepository;
    private final TaskRepository taskRepository;
    private final EventTypeRepository eventTypeRepository;
    private final TaskCategoryRepository categoryRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<TemplateResponseDto> getAvailableTemplates(Long userId, boolean usableOnly) {
        var saved = new HashSet<>(jdbc.queryForList(
                "SELECT template_id FROM saved_event_templates WHERE user_id = ?", Long.class, userId));
        return templateRepository.findByIsSystemTrueOrIsPublicTrueOrCreatorUserIdOrderByTitleAsc(userId).stream()
                .filter(t -> !usableOnly || t.getCreator().getUserId().equals(userId) || saved.contains(t.getTemplateId()))
                .map(t -> response(t, userId, saved.contains(t.getTemplateId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<TemplateResponseDto> getSystemTemplates(User admin) {
        return templateRepository.findByIsSystemTrueOrderByTitleAsc().stream()
                .map(t -> response(t, admin.getUserId(), false)).toList();
    }

    @Transactional
    public TemplateResponseDto createDraft(User user, TemplateDraftDto request, boolean system) {
        var type = eventTypeRepository.findById(request.typeId())
                .orElseThrow(() -> new AppException("Тип мероприятия не найден", HttpStatus.BAD_REQUEST));
        TemplateVisibility visibility = system ? TemplateVisibility.SYSTEM : request.visibility();
        if (visibility == null) {
            throw new AppException("Выберите видимость шаблона", HttpStatus.BAD_REQUEST);
        }
        EventTemplate template = EventTemplate.builder().creator(user).type(type)
                .title(request.title().strip()).description(request.description()).build();
        applyVisibility(template, visibility, user);
        replaceItems(template, request.items());
        return response(templateRepository.save(template), user.getUserId(), false);
    }

    @Transactional
    public TemplateResponseDto updateDraft(Long id, User user, TemplateDraftDto request, boolean system) {
        EventTemplate template = templateRepository.findForUpdate(id)
                .filter(item -> system
                        ? user.getRole() == Role.ROLE_ADMIN && Boolean.TRUE.equals(item.getIsSystem())
                        : !Boolean.TRUE.equals(item.getIsSystem()) && item.getCreator().getUserId().equals(user.getUserId()))
                .orElseThrow(() -> new AppException("Доступ к редактированию шаблона запрещён", HttpStatus.FORBIDDEN));
        var type = eventTypeRepository.findById(request.typeId())
                .orElseThrow(() -> new AppException("Тип мероприятия не найден", HttpStatus.BAD_REQUEST));
        template.setType(type);
        template.setTitle(request.title().strip());
        template.setDescription(request.description());
        replaceItems(template, request.items());
        return response(template, user.getUserId(), false);
    }

    private void replaceItems(EventTemplate template, List<TemplateDraftDto.Item> items) {
        template.getItems().clear();
        for (var item : items) {
            var category = categoryRepository.findById(item.categoryId())
                    .orElseThrow(() -> new AppException("Категория задачи не найдена", HttpStatus.BAD_REQUEST));
            var unit = unitRepository.findById(item.unitId())
                    .orElseThrow(() -> new AppException("Единица измерения не найдена", HttpStatus.BAD_REQUEST));
            if (unit.getShortName().replace(".", "").strip().equalsIgnoreCase("шт")
                    && item.quantity().stripTrailingZeros().scale() > 0) {
                throw new AppException("Для штук укажите целое количество", HttpStatus.BAD_REQUEST);
            }
            template.getItems().add(TemplateItem.builder().template(template).category(category).unit(unit)
                    .title(item.title().strip()).recommendedQuantity(item.quantity()).estimatedCost(item.estimatedCost()).build());
        }
    }

    @Transactional
    public void setSaved(Long id, Long userId, boolean saved) {
        if (saved) {
            var template = templateRepository.findForUpdate(id)
                    .filter(t -> t.isAvailableTo(userId))
                    .orElseThrow(() -> new AppException("Шаблон не найден", HttpStatus.NOT_FOUND));
            if (!template.getCreator().getUserId().equals(userId)) {
                jdbc.update("""
                        INSERT INTO saved_event_templates(user_id, template_id) VALUES (?, ?)
                        ON CONFLICT DO NOTHING
                        """, userId, id);
            }
        } else {
            jdbc.update("DELETE FROM saved_event_templates WHERE user_id = ? AND template_id = ?", userId, id);
        }
    }

    @Transactional
    public TemplateResponseDto createFromEvent(User user, CreateTemplateRequestDto request) {
        var membership = memberRepository.findById(new EventMemberId(request.eventId(), user.getUserId()))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED
                        && member.getRole() == EventMemberRole.ORGANIZER)
                .orElseThrow(() -> new AppException("Сохранить шаблон может организатор", HttpStatus.FORBIDDEN));
        var event = membership.getEvent();
        EventTemplate template = EventTemplate.builder().creator(user).type(event.getType())
                .title(request.title().strip()).description(event.getDescription()).build();
        applyVisibility(template, request.visibility(), user);
        for (var task : taskRepository.findByEventEventIdAndStatus(request.eventId(), TaskStatus.APPROVED)) {
            template.getItems().add(TemplateItem.builder().template(template).category(task.getCategory())
                    .unit(task.getUnit()).title(task.getTitle()).recommendedQuantity(task.getRequiredQuantity())
                    .estimatedCost(task.getEstimatedCost()).build());
        }
        return response(templateRepository.save(template), user.getUserId(), false);
    }

    @Transactional
    public TemplateResponseDto updateVisibility(Long id, TemplateVisibility visibility, User user) {
        EventTemplate template = templateRepository.findForUpdate(id)
                .filter(item -> item.getCreator().getUserId().equals(user.getUserId()))
                .orElseThrow(() -> new AppException("Доступ к настройкам шаблона запрещён", HttpStatus.FORBIDDEN));
        applyVisibility(template, visibility, user);
        if (visibility == TemplateVisibility.PRIVATE) {
            jdbc.update("DELETE FROM saved_event_templates WHERE template_id = ?", id);
        }
        return response(template, user.getUserId(), false);
    }

    private void applyVisibility(EventTemplate template, TemplateVisibility visibility, User user) {
        if ((visibility == TemplateVisibility.SYSTEM || Boolean.TRUE.equals(template.getIsSystem()))
                && user.getRole() != Role.ROLE_ADMIN) {
            throw new AppException("Системные шаблоны доступны только администратору", HttpStatus.FORBIDDEN);
        }
        template.setIsSystem(visibility == TemplateVisibility.SYSTEM);
        template.setPublic(visibility == TemplateVisibility.PUBLIC);
    }

    private TemplateResponseDto response(EventTemplate template, Long userId, boolean saved) {
        boolean system = Boolean.TRUE.equals(template.getIsSystem());
        var creator = template.getCreator();
        return TemplateResponseDto.builder().templateId(template.getTemplateId()).title(template.getTitle())
                .description(template.getDescription()).eventTypeName(template.getType().getName())
                .typeId(template.getType().getTypeId()).isSystem(system).createdAt(template.getCreatedAt())
                .owned(creator.getUserId().equals(userId)).saved(saved)
                .author(!system && template.isPublic() ? creator.getFirstName() + " " + creator.getLastName() : null)
                .items(template.getItems().stream().map(item -> new TemplateResponseDto.Item(
                        item.getTitle(), item.getRecommendedQuantity(), item.getUnit().getShortName(),
                        item.getCategory().getCategoryId(), item.getUnit().getUnitId(), item.getEstimatedCost())).toList())
                .visibility(system ? TemplateVisibility.SYSTEM
                        : template.isPublic() ? TemplateVisibility.PUBLIC : TemplateVisibility.PRIVATE)
                .build();
    }
}
