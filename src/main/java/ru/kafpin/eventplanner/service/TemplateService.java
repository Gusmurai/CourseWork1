package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.kafpin.eventplanner.dto.template.TemplateResponseDto;
import ru.kafpin.eventplanner.repository.EventTemplateRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TemplateService {

    private final EventTemplateRepository templateRepository;

    public List<TemplateResponseDto> getAvailableTemplates(Long userId) {
        return templateRepository.findByIsSystemTrueOrCreatorUserId(userId).stream()
                .map(t -> TemplateResponseDto.builder()
                        .templateId(t.getTemplateId())
                        .title(t.getTitle())
                        .description(t.getDescription())
                        .eventTypeName(t.getType().getName())
                        .isSystem(t.getIsSystem())
                        .createdAt(t.getCreatedAt())
                        .build())
                .collect(Collectors.toList());
    }
}
