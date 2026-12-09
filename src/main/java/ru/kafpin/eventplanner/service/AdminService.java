package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.admin.CreateNamedReferenceDto;
import ru.kafpin.eventplanner.dto.admin.CreateUnitRequestDto;
import ru.kafpin.eventplanner.dto.admin.AdminUserResponseDto;
import ru.kafpin.eventplanner.dto.admin.UpdateAdminUserRequestDto;
import ru.kafpin.eventplanner.entity.EventType;
import ru.kafpin.eventplanner.entity.TaskCategory;
import ru.kafpin.eventplanner.entity.UnitOfMeasure;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.EventTypeRepository;
import ru.kafpin.eventplanner.repository.TaskCategoryRepository;
import ru.kafpin.eventplanner.repository.UnitOfMeasureRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final EventTypeRepository eventTypeRepository;
    private final TaskCategoryRepository taskCategoryRepository;
    private final UnitOfMeasureRepository unitOfMeasureRepository;

    @Transactional(readOnly = true)
    public List<AdminUserResponseDto> getUsers() {
        return userRepository.findAll(Sort.by("lastName", "firstName", "userId")).stream()
                .map(this::mapUser)
                .toList();
    }

    @CacheEvict(value = "users", key = "#userId")
    @Transactional
    public AdminUserResponseDto updateUser(Long userId, UpdateAdminUserRequestDto request) {
        User user = findUser(userId);
        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setPhone(request.phone());
        return mapUser(user);
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
    }

    private AdminUserResponseDto mapUser(User user) {
        return new AdminUserResponseDto(user.getUserId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                user.getPhone(), user.getRole(), user.getIsActive());
    }

    // 3. @CacheEvict (по ключу): Если админ заблокировал пользователя, удаляем его из кэша,
    // чтобы при следующем запросе статус прочитался актуальным прямо из базы данных!
    @CacheEvict(value = "users", key = "#userId")
    @Transactional
    public void setUserActiveStatus(Long userId, boolean active) {
        User user = findUser(userId);
        user.setIsActive(active);
        userRepository.save(user);
    }

    // @CacheEvict (allEntries = true): При добавлении нового типа сбрасываем весь список кэша типов
    @CacheEvict(value = "eventTypes", allEntries = true)
    @Transactional
    public EventType createEventType(CreateNamedReferenceDto dto) {
        return eventTypeRepository.saveAndFlush(EventType.builder().name(dto.getName().trim()).build());
    }

    @CacheEvict(value = "eventTypes", allEntries = true)
    @Transactional
    public EventType updateEventType(Integer id, CreateNamedReferenceDto dto) {
        EventType type = eventTypeRepository.findById(id)
                .orElseThrow(() -> new AppException("Тип мероприятия не найден", HttpStatus.NOT_FOUND));
        type.setName(dto.getName().trim());
        eventTypeRepository.flush();
        return type;
    }

    @CacheEvict(value = "eventTypes", allEntries = true)
    @Transactional
    public void deleteEventType(Integer id) {
        try {
            eventTypeRepository.deleteById(id);
            eventTypeRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new AppException("Невозможно удалить тип мероприятия: он используется в существующих событиях", HttpStatus.CONFLICT);
        }
    }

    // Сброс кэша категорий задач
    @CacheEvict(value = "taskCategories", allEntries = true)
    @Transactional
    public TaskCategory createTaskCategory(CreateNamedReferenceDto dto) {
        return taskCategoryRepository.saveAndFlush(TaskCategory.builder().name(dto.getName().trim()).build());
    }

    @CacheEvict(value = "taskCategories", allEntries = true)
    @Transactional
    public TaskCategory updateTaskCategory(Integer id, CreateNamedReferenceDto dto) {
        TaskCategory category = taskCategoryRepository.findById(id)
                .orElseThrow(() -> new AppException("Категория задач не найдена", HttpStatus.NOT_FOUND));
        category.setName(dto.getName().trim());
        taskCategoryRepository.flush();
        return category;
    }

    @CacheEvict(value = "taskCategories", allEntries = true)
    @Transactional
    public void deleteTaskCategory(Integer id) {
        try {
            taskCategoryRepository.deleteById(id);
            taskCategoryRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new AppException("Невозможно удалить категорию: она назначена существующим задачам", HttpStatus.CONFLICT);
        }
    }

    // Сброс кэша единиц измерения
    @CacheEvict(value = "unitsOfMeasure", allEntries = true)
    @Transactional
    public UnitOfMeasure createUnitOfMeasure(CreateUnitRequestDto dto) {
        return unitOfMeasureRepository.saveAndFlush(UnitOfMeasure.builder()
                .shortName(dto.getShortName().trim())
                .fullName(dto.getFullName().trim())
                .build());
    }

    @CacheEvict(value = "unitsOfMeasure", allEntries = true)
    @Transactional
    public UnitOfMeasure updateUnitOfMeasure(Integer id, CreateUnitRequestDto dto) {
        UnitOfMeasure unit = unitOfMeasureRepository.findById(id)
                .orElseThrow(() -> new AppException("Единица измерения не найдена", HttpStatus.NOT_FOUND));
        unit.setShortName(dto.getShortName().trim());
        unit.setFullName(dto.getFullName().trim());
        unitOfMeasureRepository.flush();
        return unit;
    }

    @CacheEvict(value = "unitsOfMeasure", allEntries = true)
    @Transactional
    public void deleteUnitOfMeasure(Integer id) {
        try {
            unitOfMeasureRepository.deleteById(id);
            unitOfMeasureRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new AppException("Невозможно удалить единицу измерения: она используется в задачах", HttpStatus.CONFLICT);
        }
    }
}
