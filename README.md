# Didgeridoo

Didgeridoo помогает командам вести задачи в общих пространствах. Через REST API участники назначают исполнителей, меняют статусы, отслеживают сроки и смотрят историю изменений. Статистика показывает, сколько задач просрочено и как они распределены по статусам.

Проект использует Java 25, Spring Boot 4.1.1 и PostgreSQL 17.

## Что понадобится

- Для запуска нужны Git и работающий Docker с Compose v2 или новее. На Windows выберите в Docker Desktop режим Linux-контейнеров.
- Для тестов установите JDK 25 и укажите его в `JAVA_HOME`. Maven Wrapper уже в репозитории.
- Для демонстрации установите Postman. При первой сборке нужен интернет.

## Запуск на Windows и Linux

Убедитесь, что свободны порты `8080` и `5432`. Выполните команды в PowerShell или Bash.

```sh
git clone --branch develop https://github.com/vijteam/didgeridoo-backend.git
cd didgeridoo-backend
docker compose --env-file postman/demo.env up --build -d
```

Дождитесь запуска приложения и откройте [проверочный запрос](http://localhost:8080/api/v1/auth/csrf). Готовый сервер вернёт JSON с полем `token`.

В Postman импортируйте [коллекцию Didgeridoo](postman/Didgeridoo.postman_collection.json) и нажмите **Run collection**. Оставьте все запросы в исходном порядке. Коллекция зарегистрирует пользователя, создаст пространство и три задачи, назначит одну из них пользователю и удалит другую. В списке и статистике останутся две задачи. Каждый прогон создаёт нового пользователя.

Регистрация не требует подтверждения email. Восстановление и смена пароля, а также смена email отложены; пароль проверяется по длине и хранится как Argon2id-хеш.

Чтобы остановить приложение и сохранить данные, выполните `docker compose --env-file postman/demo.env down`.

## Тесты

Из корня проекта запустите полную проверку. Docker должен работать. Testcontainers сам поднимет отдельный PostgreSQL.

| Система | Команда |
| --- | --- |
| Windows (PowerShell) | `.\mvnw.cmd clean verify` |
| Linux (Bash) | `./mvnw clean verify` |
