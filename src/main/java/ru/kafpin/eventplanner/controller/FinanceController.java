package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.finance.FinanceSummaryResponseDto;
import ru.kafpin.eventplanner.service.FinanceAndReportService;

@RestController
@RequestMapping("/api/events/{eventId}/finance")
@RequiredArgsConstructor
@Tag(name = "9. Финансы и Отчеты", description = "Расчет сметы, баланса и экспорт в Excel/PDF")
public class FinanceController {

    private final FinanceAndReportService financeService;

    @GetMapping("/summary")
    @Operation(summary = "Получить финансовую сводку и баланс взаиморасчетов участников (Splitwise)")
    public ResponseEntity<FinanceSummaryResponseDto> getSummary(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        return ResponseEntity.ok(financeService.calculateFinanceSummary(eventId));
    }

    @GetMapping("/export/excel")
    @Operation(summary = "Скачать финансовый отчет в формате Excel (.xlsx)")
    public ResponseEntity<byte[]> exportExcel(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        byte[] data = financeService.generateExcelReport(eventId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_finance_report.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(data);
    }

    @GetMapping("/export/pdf")
    @Operation(summary = "Скачать сводный чек-лист в формате PDF")
    public ResponseEntity<byte[]> exportPdf(@PathVariable Long eventId) {
        financeService.requireParticipant(eventId, SecurityUtils.getCurrentUser().getUserId());
        byte[] data = financeService.generatePdfReport(eventId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=event_checklist_report.pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(data);
    }
}
