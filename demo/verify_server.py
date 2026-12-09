"""API smoke test for an isolated PostgreSQL database. See README.md."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta
from decimal import Decimal
from io import BytesIO
from pathlib import Path
import subprocess
import time
from uuid import uuid4

import openpyxl
import requests


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:8080")
    parser.add_argument("--psql", default="psql")
    parser.add_argument("--output", type=Path, default=Path("target/api-verification"))
    parser.add_argument("--smtp", action="store_true", help="Assert delivery and retry against the SMTP test sink")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    suffix = uuid4().hex[:8]
    users = {}

    def sql(statement):
        return subprocess.check_output(
            [args.psql, "-XAt", "-v", "ON_ERROR_STOP=1", "-c", statement], encoding="utf-8"
        ).strip()

    def api(method, route, actor=None, payload=None, expected=200):
        headers = {"Authorization": f"Bearer {users[actor][0]}"} if actor else {}
        response = requests.request(method, args.url + "/api" + route, headers=headers,
                                    json=payload, timeout=45)
        assert response.status_code in ((expected,) if isinstance(expected, int) else expected), (
            method, route, actor, response.status_code, response.text[:500]
        )
        return response

    for actor in ("owner", "helper", "guest", "pending", "declined", "outsider"):
        email = f"{actor}-{suffix}@example.test"
        payload = {"email": email, "password": "Check-Only-26", "firstName": "Участник", "lastName": actor}
        token = api("POST", "/auth/register", payload=payload, expected=(200, 201)).json()["token"]
        users[actor] = (token, None)
        user_id = api("GET", "/users/me", actor).json()["userId"]
        users[actor] = (token, user_id)
        api("PUT", "/users/me/push-tokens", actor, {"token": f"test-{actor}-{suffix}"}, 204)

    ids = {actor: user_id for actor, (_, user_id) in users.items()}
    recipients = ",".join(str(user_id) for user_id in ids.values())
    baseline = 0

    def deliveries(expected_push, expected_email=()):
        nonlocal baseline
        # Задания сохраняются даже после отправки, поэтому фоновый обработчик не влияет на проверку.
        raw = sql(f"""SELECT channel || ':' || user_id FROM notification_deliveries
                      WHERE user_id IN ({recipients}) AND delivery_id > {baseline} AND timer_event_id IS NULL
                      ORDER BY channel, user_id""")
        expected = sorted(f"{channel}:{ids[actor]}" for channel, names in
                          (("PUSH", expected_push), ("EMAIL", expected_email)) for actor in names)
        assert sorted(raw.splitlines()) == expected, (raw, expected)
        baseline = int(sql("SELECT coalesce(max(delivery_id), 0) FROM notification_deliveries"))

    def event(title):
        result = api("POST", "/events", "owner", {"title": title, "typeId": 1}, 201).json()
        assert result["status"] == "PLANNING"
        return f"/events/{result['eventId']}"

    title = f"Проверка сметы {suffix}"
    path = event(title)
    invited = ("helper", "guest", "pending", "declined")
    api("POST", path + "/invitations", "owner", {"userIds": [ids[name] for name in invited]}, 201)
    deliveries(invited, invited)  # 11
    api("POST", path + "/invitations", "owner", {"userIds": [ids[name] for name in invited]}, 201)
    deliveries(())
    for actor in ("helper", "guest"):
        api("PUT", path + "/invitation/respond?status=ACCEPTED", actor)
        deliveries(("owner",))  # 12
    api("PUT", path + f"/members/{ids['helper']}/role?role=HELPER", "owner")
    api("PUT", path + "/invitation/respond?status=DECLINED", "declined")
    deliveries(("owner", "helper"))  # 12 с помощником

    for actor in ("pending", "declined", "outsider"):
        for endpoint in ("/options", "/chat", "/finance/summary", "/finance/export/excel", "/finance/export/pdf"):
            api("GET", path + endpoint, actor, expected=403)
        api("POST", path + "/chat", actor, {"messageText": "Проверка доступа"}, 403)
    api("POST", path + "/chat", "guest", {"messageText": "Привет, коллеги!"}, 201)
    assert api("GET", path + "/chat", "helper").json()[0]["messageText"] == "Привет, коллеги!"

    def confirm(event_path, date):
        api("POST", event_path + "/options", "owner",
            {"optionType": "DATE_TIME", "optionValue": date.isoformat(timespec="seconds")}, (200, 201))
        assert api("GET", event_path, "owner").json()["status"] == "VOTING"
        api("POST", event_path + "/options", "owner", {"optionType": "LOCATION", "optionValue": "Поляна"}, (200, 201))
        options = api("GET", event_path + "/options", "owner").json()
        by_type = {option["optionType"]: option["optionId"] for option in options}
        vote = f"/options/{by_type['DATE_TIME']}/vote"
        return vote, {"dateOptionId": by_type["DATE_TIME"], "locationOptionId": by_type["LOCATION"]}

    api("PUT", path + "/reschedule", "owner", {"newLocation": "Лес"}, 409)
    calendar_date = (datetime.now() + timedelta(days=5)).replace(hour=15, minute=0, second=0, microsecond=0)
    vote, selection = confirm(path, calendar_date)
    option = {"optionType": "LOCATION", "optionValue": "Берег"}
    api("POST", path + "/options", "guest", option, 403)
    api("POST", path + "/options", "helper", option, (200, 201))
    api("POST", vote, "pending", expected=403)
    api("POST", vote, "guest", expected=(200, 201, 204))
    api("DELETE", vote, "guest", expected=(200, 204))
    api("POST", path + "/finalize-voting", "helper", selection, 403)
    api("POST", path + "/finalize-voting", "owner", selection, (200, 204))
    api("POST", vote, "guest", expected=409)
    api("PUT", path + "/reschedule", "helper", {"newLocation": "Лес"}, 403)
    api("PUT", path + "/reschedule", "owner", {}, 400)
    upcoming = (datetime.now() + timedelta(days=1)).replace(hour=15, minute=0, second=0, microsecond=0)
    changed = {"newDate": upcoming.isoformat(timespec="seconds"), "newLocation": "Лес"}
    assert api("PUT", path + "/reschedule", "owner", changed).json()["finalLocation"] == "Лес"
    active = ("owner", "helper", "guest", "pending")
    deliveries(active, active)  # 2, перенос
    api("PUT", path + "/reschedule", "owner", changed)
    deliveries(())

    wide_title = "Подготовить запас воды, аптечку и аварийный комплект для всей группы участников на лесном маршруте"
    task = {"title": wide_title, "categoryId": 1, "unitId": 1, "requiredQuantity": 1, "estimatedCost": 42.37}
    task_id = api("POST", path + "/tasks", "owner", task, 201).json()["taskId"]
    deliveries(("helper", "guest"))  # 1
    proposal = dict(task, title="Запасной фонарь", estimatedCost=5)
    proposal_id = api("POST", path + "/tasks", "guest", proposal, 201).json()["taskId"]
    deliveries(("owner", "helper"))  # 9
    api("PUT", f"/tasks/{proposal_id}/moderation?approve=false", "helper")
    deliveries(("guest",))  # 10

    def book(actor, code):
        return api("POST", f"/tasks/{task_id}/book", actor, {"allocatedQuantity": 1}, code).status_code

    def booking_id(actor):
        tasks = api("GET", path + "/tasks", actor).json()
        item = next(result for result in tasks if result["taskId"] == task_id)
        return next(a["assignmentId"] for a in item["assignments"] if a["mine"] and a["status"] == "BOOKED")

    with ThreadPoolExecutor(max_workers=2) as executor:
        codes = list(executor.map(lambda actor: book(actor, (201, 400)), ("helper", "guest")))
    assert sorted(codes) == [201, 400], codes
    winner = ("helper", "guest")[codes.index(201)]
    staff = ("owner", "helper")
    deliveries(staff, staff)  # 8, обе параллельные операции дали одну рассылку
    assignment = booking_id(winner)
    api("DELETE", f"/assignments/{assignment}", winner)
    deliveries(staff)  # 5
    api("DELETE", f"/assignments/{assignment}", winner)
    deliveries(())
    assert api("GET", "/users/me", winner).json()["reliabilityRating"] == 0
    book(winner, 201)
    deliveries(staff, staff)
    assignment = booking_id(winner)
    api("PUT", f"/assignments/{assignment}/complete", winner, {"actualExpense": 10.01})
    deliveries(staff)  # 4
    assert api("GET", "/users/me", winner).json()["reliabilityRating"] == 50
    api("PUT", f"/assignments/{assignment}/verify-onsite", "owner")
    deliveries((winner,))  # 3

    summary = api("GET", path + "/finance/summary", "guest").json(parse_float=Decimal)
    assert (summary["totalPlanned"], summary["totalSpent"]) == (Decimal("42.37"), Decimal("10.01"))
    assert [b["share"] for b in summary["balances"]] == [Decimal("3.34"), Decimal("3.34"), Decimal("3.33")]
    balances = {b["userId"]: b for b in summary["balances"]}
    assert sum(b["balance"] for b in balances.values()) == 0
    balance = balances[ids[winner]]
    assert (balance["completedAssignments"], balance["cancelledAssignments"], balance["verifiedAssignments"]) == (1, 1, 1)
    assert sum(t["amount"] for t in summary["transfers"]) == balance["balance"]
    assert all(t["toUserId"] == ids[winner] for t in summary["transfers"])

    xlsx = api("GET", path + "/finance/export/excel", "guest").content
    workbook = openpyxl.load_workbook(BytesIO(xlsx), data_only=True)
    detail = list(workbook["Смета по задачам"].values)
    assert detail[1:] == [(wide_title, 42.37, 10.01), ("Итого", 42.37, 10.01)], detail
    rows = list(workbook["Финансовый отчет"].values)
    for row, api_row in zip(rows[6:], summary["balances"], strict=True):
        expected = (api_row["fullName"], float(api_row["totalPaid"]), float(api_row["balance"]),
                    float(api_row["reliabilityRating"]), float(api_row["share"]), api_row["completedAssignments"],
                    api_row["cancelledAssignments"], api_row["verifiedAssignments"], api_row["activeAssignments"])
        assert row == expected, (row, expected)
    transfers = list(workbook["Рекомендуемые переводы"].values)[1:]
    assert transfers == [(t["fromName"], t["toName"], float(t["amount"])) for t in summary["transfers"]]
    (args.output / "finance.xlsx").write_bytes(xlsx)
    pdf = api("GET", path + "/finance/export/pdf", "guest").content
    assert pdf.startswith(b"%PDF-")
    (args.output / "checklist.pdf").write_bytes(pdf)

    api("POST", f"/users/friends/{ids['outsider']}", "guest", expected=(200, 201))
    deliveries(("outsider",), ("outsider",))  # 13
    api("PUT", f"/users/friends/{ids['guest']}/response?accept=false", "outsider")
    deliveries(("guest",))  # 14, отклонение
    api("POST", f"/users/friends/{ids['outsider']}", "guest", expected=(200, 201))
    deliveries(("outsider",), ("outsider",))
    api("PUT", f"/users/friends/{ids['guest']}/response?accept=true", "outsider")
    deliveries(("guest",))  # 14, принятие

    api("PUT", path + "/cancel", "guest", expected=403)
    zero_path = event(f"Проверка таймера {suffix}")
    warning_date = (datetime.now() + timedelta(days=3)).replace(hour=15, minute=0, second=0, microsecond=0)
    _, choices = confirm(zero_path, warning_date)
    api("POST", zero_path + "/finalize-voting", "owner", choices, (200, 204))

    def wait_for_query(statement, expected, timeout=45):
        until = time.monotonic() + timeout
        while time.monotonic() < until:
            if sql(statement) == expected:
                return
            time.sleep(0.5)
        raise AssertionError((statement, sql(statement), expected))

    # Для теста задайте интервал таймера секундами через APPLICATION_NOTIFICATIONS_REMINDER_CRON.
    event_id = int(path.rsplit("/", 1)[1])
    zero_id = int(zero_path.rsplit("/", 1)[1])
    reminders = f"FROM notification_deliveries WHERE timer_event_id IN ({event_id}, {zero_id})"
    wait_for_query(f"SELECT count(*) {reminders}", "8")
    time.sleep(2.2)
    assert sql(f"""SELECT string_agg(timer_event_id || ':' || channel || ':' || user_id, ',' ORDER BY timer_event_id, channel, user_id)
                    FROM (SELECT * FROM notification_deliveries WHERE timer_event_id IN ({event_id}, {zero_id})
                          ORDER BY timer_event_id, channel, user_id) d""").split(",") == [
        f"{eid}:{channel}:{ids[actor]}" for eid, actors in
        ((event_id, ("owner", "helper", "guest")), (zero_id, ("owner",)))
        for channel in ("EMAIL", "PUSH") for actor in actors
    ]
    baseline = int(sql("SELECT max(delivery_id) FROM notification_deliveries"))
    assert api("PUT", path + "/cancel", "owner").json()["status"] == "CANCELLED"
    deliveries(active, active)  # 2, отмена
    api("PUT", path + "/cancel", "owner")
    deliveries(())
    api("PUT", path + "/complete", "owner", expected=409)
    api("PUT", path + "/reschedule", "owner", changed, 409)
    api("POST", path + "/chat", "guest", {"messageText": "Закрыто"}, 409)
    api("GET", path + "/chat", "guest")
    sql(f"UPDATE events SET final_date = localtimestamp - interval '1 minute' WHERE event_id = {zero_id}")
    wait_for_query(f"SELECT status FROM events WHERE event_id = {zero_id}", "COMPLETED")
    api("PUT", zero_path + "/cancel", "owner", expected=409)

    if args.smtp:
        failure = f"channel = 'EMAIL' AND user_id IN ({recipients}) AND attempts = 1 AND delivered_at IS NULL"
        success = f"channel = 'EMAIL' AND user_id IN ({recipients}) AND attempts = 2 AND delivered_at IS NOT NULL"
        wait_for_query(f"SELECT count(*) FROM notification_deliveries WHERE ({failure}) OR ({success})", "1")
        sql(f"UPDATE notification_deliveries SET next_attempt_at = now() WHERE {failure}")
        wait_for_query(f"SELECT count(*) FROM notification_deliveries WHERE {success}", "1")

    print("OK: права, статусы, конкурентное бронирование, рейтинг, смета, Excel и матрица из 14 триггеров")
    if args.smtp:
        print("OK: SMTP с временным отказом и повторной доставкой")


if __name__ == "__main__":
    main()

