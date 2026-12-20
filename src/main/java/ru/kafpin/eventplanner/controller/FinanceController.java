package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.finance.DisciplineReportDto;
import ru.kafpin.eventplanner.dto.finance.FinanceSummaryResponseDto;
import ru.kafpin.eventplanner.exception.ErrorResponseDto;
import ru.kafpin.eventplanner.service.FinanceAndReportService;

@RestController
@RequestMapping("/api/events/{eventId}/finance")
@RequiredArgsConstructor
@Tag(name = "9. Финансы и Отчеты", description = "Расчет сметы, баланса и экспорт в Excel/PDF")
@ApiResponse(responseCode = "403", description = "Нет действующего JWT, роли ROLE_USER "
        + "или подтвержденного участия в мероприятии", content = @Content)
public class FinanceController {

    private static final String PARTICIPANT_ACCESS = "Требуется JWT учетной записи ROLE_USER и подтвержденное "
            + "участие в мероприятии (ACCEPTED). Подходит любая роль в мероприятии: организатор, помощник или гость.";
    private static final String XLSX_MEDIA_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String ATTACHMENT_DESCRIPTION = "Имя файла для скачивания";
    private static final String GENERATION_FAILURE = "Ошибка при формировании файла";

    private final FinanceAndReportService financeService;

    @GetMapping("/summary")
    @Operation(summary = "Получить финансовую сводку и взаиморасчеты", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "План, фактические расходы, доли участников и переводы",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = FinanceSummaryResponseDto.class),
                    examples = @ExampleObject(name = "Фрагмент сводки по пикнику", value = """
                            {
                              "totalPlanned": 6050.00,
                              "totalSpent": 5250.00,
                              "acceptedMemberCount": 3,
                              "sharePerPerson": 1750.00
                            }
                            """)))
    public ResponseEntity<FinanceSummaryResponseDto> getSummary(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        return ResponseEntity.ok(financeService.calculateFinanceSummary(eventId));
    }

    @GetMapping("/export/excel")
    @Operation(summary = "Скачать финансовый отчет в Excel", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "Файл со сметой и взаиморасчетами",
            headers = @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = ATTACHMENT_DESCRIPTION,
                    schema = @Schema(type = "string", example = "attachment; filename=event_finance_report.xlsx")),
            content = @Content(mediaType = XLSX_MEDIA_TYPE, schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "500", description = GENERATION_FAILURE,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<byte[]> exportExcel(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        byte[] data = financeService.generateExcelReport(eventId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_finance_report.xlsx")
                .contentType(MediaType.parseMediaType(XLSX_MEDIA_TYPE))
                .body(data);
    }

    @GetMapping("/export/pdf")
    @Operation(summary = "Скачать сводный чек-лист в PDF", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "PDF со списком задач и их готовностью",
            headers = @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = ATTACHMENT_DESCRIPTION,
                    schema = @Schema(type = "string", example = "attachment; filename=event_checklist_report.pdf")),
            content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "500", description = GENERATION_FAILURE,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        byte[] data = financeService.generatePdfReport(eventId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_checklist_report.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(data);
    }

    @GetMapping("/discipline")
    @Operation(summary = "Получить справку о дисциплине участников", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "Показатели дисциплины по мероприятию",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = DisciplineReportDto.class)))
    public DisciplineReportDto getDiscipline(@PathVariable Long eventId) {
        return financeService.calculateDisciplineReport(eventId, SecurityUtils.getCurrentUser().getUserId());
    }

    @GetMapping("/discipline/export/excel")
    @Operation(summary = "Скачать справку о дисциплине в Excel", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "Таблица с показателями дисциплины",
            headers = @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = ATTACHMENT_DESCRIPTION,
                    schema = @Schema(type = "string", example = "attachment; filename=event_discipline.xlsx")),
            content = @Content(mediaType = XLSX_MEDIA_TYPE, schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "500", description = GENERATION_FAILURE,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<byte[]> exportDisciplineExcel(@PathVariable Long eventId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_discipline.xlsx")
                .contentType(MediaType.parseMediaType(XLSX_MEDIA_TYPE))
                .body(financeService.generateDisciplineExcel(getDiscipline(eventId)));
    }

    @GetMapping("/discipline/export/pdf")
    @Operation(summary = "Скачать справку о дисциплине в PDF", description = PARTICIPANT_ACCESS)
    @ApiResponse(responseCode = "200", description = "PDF с показателями дисциплины",
            headers = @Header(name = HttpHeaders.CONTENT_DISPOSITION, description = ATTACHMENT_DESCRIPTION,
                    schema = @Schema(type = "string", example = "attachment; filename=event_discipline.pdf")),
            content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "500", description = GENERATION_FAILURE,
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<byte[]> exportDisciplinePdf(@PathVariable Long eventId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_discipline.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(financeService.generateDisciplinePdf(getDiscipline(eventId)));
    }
}
