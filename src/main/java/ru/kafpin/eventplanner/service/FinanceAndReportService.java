package ru.kafpin.eventplanner.service;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import ru.kafpin.eventplanner.dto.finance.FinanceSummaryResponseDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Рассчитывает смету, взаиморасчёты и формирует отчёты мероприятия. */
@Service
@RequiredArgsConstructor
public class FinanceAndReportService {

    private final EventRepository eventRepository;
    private final EventMemberRepository eventMemberRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final TaskRepository taskRepository;

    @Transactional(readOnly = true)
    public void requireParticipant(Long eventId, Long userId) {
        eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Смета доступна участникам мероприятия", HttpStatus.FORBIDDEN));
    }

    /**
     * Распределяет фактические расходы между принявшими приглашение.
     * Остаток в копейках распределяется по возрастанию идентификаторов участников.
     * @param eventId идентификатор мероприятия
     * @return итоги и точный список переводов
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FinanceSummaryResponseDto calculateFinanceSummary(Long eventId) {
        eventRepository.findById(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));

        BigDecimal totalPlanned = taskRepository.findByEventEventIdAndStatus(eventId, TaskStatus.APPROVED).stream()
                .map(Task::getEstimatedCost)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<EventMember> members = eventMemberRepository.findByIdEventId(eventId).stream()
                .filter(m -> m.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .sorted(Comparator.comparing(member -> member.getUser().getUserId()))
                .toList();

        int memberCount = members.size();
        List<TaskAssignment> completedAssignments = assignmentRepository.findByTaskEventEventId(eventId).stream()
                .filter(a -> a.getStatus() == AssignmentStatus.COMPLETED || a.getStatus() == AssignmentStatus.CONFIRMED_ON_SITE)
                .toList();
        BigDecimal totalSpent = completedAssignments.stream()
                .map(TaskAssignment::getActualExpense)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (memberCount == 0) {
            return FinanceSummaryResponseDto.builder()
                    .totalPlanned(totalPlanned)
                    .totalSpent(totalSpent)
                    .acceptedMemberCount(0)
                    .sharePerPerson(BigDecimal.ZERO)
                    .balances(List.of())
                    .transfers(List.of())
                    .build();
        }

        BigDecimal sharePerPerson = totalSpent.divide(BigDecimal.valueOf(memberCount), 2, RoundingMode.HALF_UP);
        BigDecimal baseShare = totalSpent.divide(BigDecimal.valueOf(memberCount), 2, RoundingMode.DOWN);
        int extraKopecks = totalSpent.subtract(baseShare.multiply(BigDecimal.valueOf(memberCount)))
                .movePointRight(2).intValueExact();

        // Группируем траты по пользователям
        Map<Long, BigDecimal> userPaidMap = completedAssignments.stream()
                .collect(Collectors.groupingBy(
                        assignment -> assignment.getUser().getUserId(),
                        HashMap::new,
                        Collectors.mapping(
                                TaskAssignment::getActualExpense,
                                Collectors.reducing(BigDecimal.ZERO, BigDecimal::add)
                        )
                ));

        List<FinanceSummaryResponseDto.MemberBalanceDto> balances = new ArrayList<>();
        for (int index = 0; index < members.size(); index++) {
            User user = members.get(index).getUser();
            BigDecimal paid = userPaidMap.remove(user.getUserId());
            // Последние копейки распределяем по одной между первыми участниками.
            BigDecimal share = index < extraKopecks ? baseShare.add(new BigDecimal("0.01")) : baseShare;

            balances.add(toBalance(user, paid == null ? BigDecimal.ZERO : paid, share));
        }

        // Ранее внесённые расходы учитываем и для тех, кто не входит в текущий список участников.
        Map<Long, User> otherPayers = new TreeMap<>();
        for (TaskAssignment assignment : completedAssignments) {
            User user = assignment.getUser();
            if (userPaidMap.getOrDefault(user.getUserId(), BigDecimal.ZERO).signum() > 0) {
                otherPayers.putIfAbsent(user.getUserId(), user);
            }
        }
        otherPayers.forEach((userId, user) ->
                balances.add(toBalance(user, userPaidMap.get(userId), BigDecimal.ZERO)));

        return FinanceSummaryResponseDto.builder()
                .totalPlanned(totalPlanned)
                .totalSpent(totalSpent)
                .acceptedMemberCount(memberCount)
                .sharePerPerson(sharePerPerson)
                .balances(balances)
                .transfers(calculateTransfers(balances))
                .build();
    }

    private FinanceSummaryResponseDto.MemberBalanceDto toBalance(User user, BigDecimal paid, BigDecimal share) {
        var discipline = AssignmentDiscipline.from(assignmentRepository.findByUserUserId(user.getUserId()));
        return FinanceSummaryResponseDto.MemberBalanceDto.builder()
                .userId(user.getUserId())
                .fullName(user.getFirstName() + " " + user.getLastName())
                .totalPaid(paid)
                .share(share)
                .balance(paid.subtract(share))
                .reliabilityRating(discipline.rating())
                .completedAssignments(discipline.completed())
                .cancelledAssignments(discipline.cancelled())
                .verifiedAssignments(discipline.verified())
                .activeAssignments(discipline.booked())
                .build();
    }

    private record OutstandingBalance(FinanceSummaryResponseDto.MemberBalanceDto member, BigDecimal amount) {}

    private List<FinanceSummaryResponseDto.TransferDto> calculateTransfers(
            List<FinanceSummaryResponseDto.MemberBalanceDto> balances) {
        var debtors = new ArrayDeque<OutstandingBalance>();
        var creditors = new ArrayDeque<OutstandingBalance>();
        for (var member : balances) {
            if (member.getBalance().signum() < 0) {
                debtors.addLast(new OutstandingBalance(member, member.getBalance().negate()));
            } else if (member.getBalance().signum() > 0) {
                creditors.addLast(new OutstandingBalance(member, member.getBalance()));
            }
        }

        var transfers = new ArrayList<FinanceSummaryResponseDto.TransferDto>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            var debtor = debtors.removeFirst();
            var creditor = creditors.removeFirst();
            BigDecimal payment = debtor.amount().min(creditor.amount());
            transfers.add(new FinanceSummaryResponseDto.TransferDto(
                    debtor.member().getUserId(), debtor.member().getFullName(),
                    creditor.member().getUserId(), creditor.member().getFullName(), payment));
            if (debtor.amount().compareTo(payment) > 0) {
                debtors.addFirst(new OutstandingBalance(debtor.member(), debtor.amount().subtract(payment)));
            }
            if (creditor.amount().compareTo(payment) > 0) {
                creditors.addFirst(new OutstandingBalance(creditor.member(), creditor.amount().subtract(payment)));
            }
        }
        return transfers;
    }

    // Генерация Excel отчета (Apache POI)
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public byte[] generateExcelReport(Long eventId) {
        FinanceSummaryResponseDto summary = calculateFinanceSummary(eventId);
        Event event = eventRepository.findById(eventId).orElseThrow();

        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Финансовый отчет");

            Row titleRow = sheet.createRow(0);
            titleRow.createCell(0).setCellValue("Финансовый отчет по мероприятию: " + event.getTitle());

            Row summaryRow1 = sheet.createRow(2);
            summaryRow1.createCell(0).setCellValue("Общая сумма трат:");
            summaryRow1.createCell(1).setCellValue(summary.getTotalSpent().doubleValue());

            Row summaryRow2 = sheet.createRow(3);
            summaryRow2.createCell(0).setCellValue("Средняя доля на человека:");
            summaryRow2.createCell(1).setCellValue(summary.getSharePerPerson().doubleValue());

            Row plannedRow = sheet.createRow(4);
            plannedRow.createCell(0).setCellValue("Плановые расходы:");
            plannedRow.createCell(1).setCellValue(summary.getTotalPlanned().doubleValue());

            Row headerRow = sheet.createRow(5);
            headerRow.createCell(0).setCellValue("Участник");
            headerRow.createCell(1).setCellValue("Потрачено (руб.)");
            headerRow.createCell(2).setCellValue("Баланс (+ возврат / - долг)");
            headerRow.createCell(3).setCellValue("Рейтинг надежности (%)");
            headerRow.createCell(4).setCellValue("Доля участника (руб.)");
            headerRow.createCell(5).setCellValue("Выполнено за всё время");
            headerRow.createCell(6).setCellValue("Отменено за всё время");
            headerRow.createCell(7).setCellValue("Из них подтверждено");
            headerRow.createCell(8).setCellValue("Активных броней");

            int rowIdx = 6;
            for (FinanceSummaryResponseDto.MemberBalanceDto b : summary.getBalances()) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(b.getFullName());
                row.createCell(1).setCellValue(b.getTotalPaid().doubleValue());
                row.createCell(2).setCellValue(b.getBalance().doubleValue());
                row.createCell(3).setCellValue(b.getReliabilityRating() != null ? b.getReliabilityRating() : 100.0);
                row.createCell(4).setCellValue(b.getShare().doubleValue());
                row.createCell(5).setCellValue(b.getCompletedAssignments());
                row.createCell(6).setCellValue(b.getCancelledAssignments());
                row.createCell(7).setCellValue(b.getVerifiedAssignments());
                row.createCell(8).setCellValue(b.getActiveAssignments());
            }

            Sheet transfers = workbook.createSheet("Рекомендуемые переводы");
            Row transferHeader = transfers.createRow(0);
            transferHeader.createCell(0).setCellValue("Кто платит");
            transferHeader.createCell(1).setCellValue("Кому");
            transferHeader.createCell(2).setCellValue("Сумма (руб.)");
            int transferIndex = 1;
            for (var transfer : summary.getTransfers()) {
                Row row = transfers.createRow(transferIndex++);
                row.createCell(0).setCellValue(transfer.fromName());
                row.createCell(1).setCellValue(transfer.toName());
                row.createCell(2).setCellValue(transfer.amount().doubleValue());
            }
            sheet.setColumnWidth(0, 40 * 256);
            for (int column = 1; column < 9; column++) {
                sheet.setColumnWidth(column, 29 * 256);
            }
            transfers.setColumnWidth(0, 34 * 256);
            transfers.setColumnWidth(1, 34 * 256);
            transfers.setColumnWidth(2, 18 * 256);
            writeExpenseDetails(workbook, eventId, summary);
            workbook.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new AppException("Ошибка генерации Excel отчета", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private void writeExpenseDetails(Workbook workbook, Long eventId, FinanceSummaryResponseDto summary) {
        List<Task> tasks = taskRepository.findByEventEventId(eventId);
        Map<Long, BigDecimal> spent = assignmentRepository.findByTaskEventEventId(eventId).stream()
                .filter(a -> a.getStatus() == AssignmentStatus.COMPLETED || a.getStatus() == AssignmentStatus.CONFIRMED_ON_SITE)
                .collect(Collectors.groupingBy(a -> a.getTask().getTaskId(), Collectors.reducing(
                        BigDecimal.ZERO, TaskAssignment::getActualExpense, BigDecimal::add)));
        Sheet details = workbook.createSheet("Смета по задачам");
        Row header = details.createRow(0);
        header.createCell(0).setCellValue("Задача");
        header.createCell(1).setCellValue("План (руб.)");
        header.createCell(2).setCellValue("Факт (руб.)");
        var titleStyle = workbook.createCellStyle();
        titleStyle.setWrapText(true);
        var moneyStyle = workbook.createCellStyle();
        moneyStyle.setDataFormat(workbook.createDataFormat().getFormat("#,##0.00"));
        int rowIndex = 1;
        for (Task task : tasks.stream()
                .filter(t -> t.getStatus() == TaskStatus.APPROVED || spent.containsKey(t.getTaskId()))
                .sorted(Comparator.comparing(Task::getTaskId)).toList()) {
            Row row = details.createRow(rowIndex++);
            var title = row.createCell(0);
            title.setCellValue(task.getTitle());
            title.setCellStyle(titleStyle);
            row.setHeightInPoints(15 * (1 + task.getTitle().length() / 55));
            BigDecimal planned = task.getStatus() == TaskStatus.APPROVED
                    ? Objects.requireNonNullElse(task.getEstimatedCost(), BigDecimal.ZERO) : BigDecimal.ZERO;
            setMoney(row, 1, planned, moneyStyle);
            setMoney(row, 2, spent.getOrDefault(task.getTaskId(), BigDecimal.ZERO), moneyStyle);
        }
        Row totals = details.createRow(rowIndex);
        totals.createCell(0).setCellValue("Итого");
        setMoney(totals, 1, summary.getTotalPlanned(), moneyStyle);
        setMoney(totals, 2, summary.getTotalSpent(), moneyStyle);
        details.setColumnWidth(0, 60 * 256);
        details.setColumnWidth(1, 18 * 256);
        details.setColumnWidth(2, 18 * 256);
        details.createFreezePane(0, 1);
    }

    private void setMoney(Row row, int column, BigDecimal amount, CellStyle style) {
        var cell = row.createCell(column);
        cell.setCellValue(amount.doubleValue());
        cell.setCellStyle(style);
    }

    // Генерация PDF отчета (OpenPDF)
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public byte[] generatePdfReport(Long eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));
        List<Task> tasks = taskRepository.findByEventEventId(eventId).stream()
                .filter(task -> task.getStatus() == TaskStatus.APPROVED)
                .sorted(Comparator.comparing(Task::getTaskId))
                .toList();
        var assignedByTask = assignmentRepository.findByTaskEventEventId(eventId).stream()
                .filter(a -> a.getStatus() != AssignmentStatus.CANCELLED)
                .collect(Collectors.groupingBy(a -> a.getTask().getTaskId()));

        try (ByteArrayOutputStream out = new ByteArrayOutputStream();
             InputStream fontData = BaseFont.class.getResourceAsStream("/font-fallback/LiberationSans-Regular.ttf")) {
            if (fontData == null) {
                throw new IllegalStateException("Отсутствует шрифт для PDF");
            }
            BaseFont unicodeFont = BaseFont.createFont(
                    "LiberationSans-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED,
                    true, fontData.readAllBytes(), null);
            Document document = new Document();
            PdfWriter.getInstance(document, out);
            document.open();

            Font titleFont = new Font(unicodeFont, 16, Font.BOLD);
            Font bodyFont = new Font(unicodeFont, 12);

            document.add(new Paragraph("Чек-лист и статус подготовки мероприятия", titleFont));
            document.add(new Paragraph("Название: " + event.getTitle(), bodyFont));
            document.add(new Paragraph("Локация: " + (event.getFinalLocation() != null ? event.getFinalLocation() : "Не указана"), bodyFont));
            document.add(new Paragraph("\nСписок задач и ресурсов:", titleFont));

            PdfPTable table = new PdfPTable(4);
            table.setWidthPercentage(100);
            table.setWidths(new float[]{47, 21, 12, 20});
            table.setSpacingBefore(8);
            table.getDefaultCell().setPadding(5);
            table.setHeaderRows(1);
            table.addCell(new PdfPCell(new Phrase("Задача", bodyFont)));
            table.addCell(new PdfPCell(new Phrase("Категория", bodyFont)));
            table.addCell(new PdfPCell(new Phrase("Кол-во", bodyFont)));
            table.addCell(new PdfPCell(new Phrase("Готовность", bodyFont)));

            for (Task t : tasks) {
                table.addCell(new Phrase(t.getTitle(), bodyFont));
                table.addCell(new Phrase(t.getCategory().getName(), bodyFont));
                table.addCell(new Phrase(t.getRequiredQuantity().toString() + " " + t.getUnit().getShortName(), bodyFont));
                var assignments = assignedByTask.getOrDefault(t.getTaskId(), List.of());
                BigDecimal done = assignments.stream()
                        .filter(a -> a.getStatus() != AssignmentStatus.BOOKED)
                        .map(TaskAssignment::getAllocatedQuantity)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal allocated = assignments.stream().map(TaskAssignment::getAllocatedQuantity)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                String progress = done.compareTo(t.getRequiredQuantity()) >= 0 ? "Выполнена"
                        : allocated.compareTo(t.getRequiredQuantity()) >= 0 ? "Забронирована"
                        : "Свободно " + t.getRequiredQuantity().subtract(allocated).stripTrailingZeros().toPlainString();
                table.addCell(new Phrase(progress, bodyFont));
            }

            document.add(table);
            document.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new AppException("Ошибка генерации PDF отчета", HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}
