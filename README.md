# Event Planner

Серверная часть курсового проекта «Координатор совместного планирования мероприятий». REST API для Android-клиента поддерживает приглашения, голосование за дату и место, распределение задач, учёт расходов и выгрузку отчётов.

Стек — Java 17, Spring Boot 3.3, Maven, PostgreSQL и Flyway.

## Сборка

Установите JDK 17 и настройте `JAVA_HOME`. Выполните из корня репозитория в PowerShell.

```powershell
.\mvnw.cmd -DskipTests package
```

Результат сборки — `target/event-planner-0.0.1-SNAPSHOT.jar`.

## Запуск

Запустите PostgreSQL и создайте пустую базу `event_planner_db`. При первом старте Flyway создаст таблицы и заполнит справочники.

```powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:postgresql://localhost:5432/event_planner_db'
$env:SPRING_DATASOURCE_USERNAME = 'postgres'
$env:SPRING_DATASOURCE_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Пароль PostgreSQL' -AsSecureString)).Password

$key = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($key)
$rng.Dispose()
$env:EVENTPLANNER_JWT_SECRET = [Convert]::ToBase64String($key)

java -jar target/event-planner-0.0.1-SNAPSHOT.jar '--spring.mail.username=' '--spring.mail.password='
```

Откройте [Swagger UI](http://localhost:8080/swagger-ui.html). Используйте один и тот же `EVENTPLANNER_JWT_SECRET` между запусками, чтобы сохранять действительность ранее выданных токенов.

Команда запуска подходит для локальной работы без SMTP. Для отправки писем задайте `SPRING_MAIL_USERNAME` и `SPRING_MAIL_PASSWORD` и уберите пустые аргументы почты из команды.
