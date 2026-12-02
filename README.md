<a name="top"></a>

![Didgeridoo · задачи командного пространства](docs/brand/cover.png)

# Didgeridoo Backend

Сервер для команд, которые ведут задачи в отдельных рабочих пространствах. У задачи есть статус, исполнитель и история изменений. По ним можно узнать, кто сейчас отвечает за работу и когда она перешла на следующий этап. Проект в разработке.

[![Java 25](https://img.shields.io/badge/Java_25-315B48?style=flat-square&logo=openjdk&logoColor=white)](pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-315B48?style=flat-square&logo=springboot&logoColor=white)](pom.xml)
[![Web MVC](https://img.shields.io/badge/Web_MVC-315B48?style=flat-square&logo=spring&logoColor=white)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskReadingController.java)
[![Spring Modulith](https://img.shields.io/badge/Spring_Modulith-315B48?style=flat-square&logo=spring&logoColor=white)](src/test/java/io/github/vijteam/didgeridoo/ModularityTest.java)
[![Spring Security](https://img.shields.io/badge/Spring_Security-315B48?style=flat-square&logo=springsecurity&logoColor=white)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/controller/SpaceSessionSecurity.java)

[![PostgreSQL 17](https://img.shields.io/badge/PostgreSQL_17-315B48?style=flat-square&logo=postgresql&logoColor=white)](compose.yaml)
[![Spring Data JPA](https://img.shields.io/badge/Spring_Data_JPA-315B48?style=flat-square&logo=spring&logoColor=white)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/repository/TaskRepository.java)
[![Flyway](https://img.shields.io/badge/Flyway-315B48?style=flat-square&logo=flyway&logoColor=white)](src/main/resources/db/migration)
[![JDBC](https://img.shields.io/badge/JDBC-315B48?style=flat-square)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/repository/JdbcSpaceCreationRequests.java)
[![Транзакции](https://img.shields.io/badge/%D0%A2%D1%80%D0%B0%D0%BD%D0%B7%D0%B0%D0%BA%D1%86%D0%B8%D0%B8-315B48?style=flat-square)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/service/SpaceCreationWorkflow.java)

[![REST API](https://img.shields.io/badge/REST_API-315B48?style=flat-square)](#api)
[![CSRF](https://img.shields.io/badge/CSRF-315B48?style=flat-square)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/controller/SpaceSessionSecurity.java)
[![JSON](https://img.shields.io/badge/JSON-315B48?style=flat-square&logo=json&logoColor=white)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskRequestParserTest.java)
[![История задач](https://img.shields.io/badge/%D0%98%D1%81%D1%82%D0%BE%D1%80%D0%B8%D1%8F_%D0%B7%D0%B0%D0%B4%D0%B0%D1%87-315B48?style=flat-square)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/service/TaskHistoryService.java)
[![Теги задач](https://img.shields.io/badge/%D0%A2%D0%B5%D0%B3%D0%B8_%D0%B7%D0%B0%D0%B4%D0%B0%D1%87-315B48?style=flat-square)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/service/TaskTagTest.java)

[![Docker Compose](https://img.shields.io/badge/Docker_Compose-315B48?style=flat-square&logo=docker&logoColor=white)](compose.yaml)
[![Maven Wrapper](https://img.shields.io/badge/Maven_Wrapper-315B48?style=flat-square&logo=apachemaven&logoColor=white)](mvnw)
[![Spotless](https://img.shields.io/badge/Spotless-315B48?style=flat-square)](pom.xml)
[![Testcontainers](https://img.shields.io/badge/Testcontainers-315B48?style=flat-square&logo=testcontainers&logoColor=white)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskReadingHttpPersistenceTest.java)
[![Build and Test · develop](https://github.com/vijteam/didgeridoo-backend/actions/workflows/ci.yml/badge.svg?branch=develop)](https://github.com/vijteam/didgeridoo-backend/actions/workflows/ci.yml?query=branch%3Adevelop)

[Быстрый запуск](#quickstart) · [Пример API](#api) · [Польза для команды](#value) · [Ограничения](#limits) · [Архитектура](#architecture) · [Разработка](docs/development.md)

<a name="quickstart"></a>

## Быстрый запуск

Из корня репозитория запустите backend и PostgreSQL 17 через Docker Compose. JDK и Maven уже входят в образ сборки.

1. При первом запуске создайте файл настроек. Если у вас уже есть `.env`, используйте его.

   ```bash
   cp .env.example .env
   ```

2. Задайте локальный пароль в `DB_PASSWORD` внутри `.env`, затем выполните:

   ```bash
   docker compose up --build -d
   docker compose logs -f backend
   ```

3. Дождитесь строки `Started DidgeridooApplication`. Нажмите Ctrl+C, чтобы выйти из просмотра логов. Сервис продолжит работу на `http://localhost:8080`. Если поменяли `APP_PORT`, подставьте свой порт в запрос ниже.

<a name="api"></a>

## Пример API

На свежей базе можно проверить маршрут списка задач без тестовых аккаунтов. Отправьте запрос с примером UUID пространства:

```bash
curl -i http://localhost:8080/api/v1/spaces/00000000-0000-0000-0000-000000000001/tasks
```

Ожидаемый ответ без сессии: **HTTP 401**, в теле:

```json
{"code":"UNAUTHENTICATED","message":"Authentication required"}
```

Так можно проверить, что контроллер принимает запросы и требует авторизацию до чтения задач. У корневого адреса `/` нет страницы. Чтобы остановить сервис и сохранить локальную базу, выполните `docker compose down`.

### Как выглядит чтение истории с доступом

В [интеграционном тесте](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskReadingHttpPersistenceTest.java) участник открывает историю задачи через `GET /api/v1/spaces/{spaceId}/tasks/{taskId}/changes`. Для задачи с названием `Persisted` контроллер возвращает HTTP 200. Фрагмент первого события показывает, какое поле заполнили при создании:

```json
{
  "kind": "CREATED",
  "changedFields": {"title": {"new": "Persisted"}}
}
```

Тест использует PostgreSQL и тестовый адаптер авторизации. После потери доступа к пространству тот же запрос возвращает HTTP 404.

<a name="value"></a>

## Польза для команды

Перед планёркой руководителю нужно понять, у кого задача и на каком этапе она задержалась. Текущий исполнитель и статус дают ответ на первый вопрос, а история смены статусов помогает восстановить ход работы. Участники видят задачи в пределах своего пространства.

Гипотеза для пилота: поиск причины задержки по истории задачи займёт меньше времени, чем восстановление событий по переписке. Её можно проверить на одинаковом наборе задач, сравнив время до правильного ответа обоими способами.

<a name="limits"></a>

## Что доступно сейчас

| Сценарий | Состояние в этой версии |
| --- | --- |
| Прочитать список задач, карточку и историю | Есть GET-маршруты. Для доступа к данным требуется доверенная аутентификация и членство в пространстве. В стандартном локальном запуске вход пользователя ещё не подключён. |
| Создать задачу, назначить исполнителя, сменить статус | Операции реализованы в сервисах. HTTP-запись задач по умолчанию выключена. Для её подключения требуются проверка сессии и CSRF-защита. |
| Искать по тегу, исполнителю или дедлайну | Фильтры доступны во внутреннем сервисе поиска. Публичный GET списка поддерживает пагинацию через `page` и `size`. |
| Узнать, сколько задач в каждом статусе | Межмодульный Java API считает задачи пространства и назначения конкретного исполнителя. Отдельного HTTP-отчёта для этих показателей пока нет. |

<a name="architecture"></a>

## Как устроен проект

Один сервер на Java 25 и Spring Boot обслуживает запросы к PostgreSQL. При чтении карточки задачи модуль задач запрашивает роль участника у модуля пространств, прежде чем вернуть данные.

![Архитектура backend. Чтение задач и создание пространства от HTTP до PostgreSQL](docs/brand/backend.svg)

[Открыть диаграмму крупнее](docs/brand/backend.svg)

**Чтение задач.** Контроллер получает идентификатор пользователя через `TaskActorResolver`. Сервис проверяет членство через публичный контракт `SpaceAccess`, затем читает задачи или историю в пределах выбранного пространства. Запрос без сессии возвращает HTTP 401. Если у пользователя нет доступа к пространству, клиент получает HTTP 404.

**Создание пространства.** В одной транзакции workflow резервирует ключ запроса, создаёт пространство с владельцем, инициализирует статусы и сохраняет результат. При повторе запроса с тем же ключом и именем сервис возвращает уже созданное пространство. Если имя для того же ключа изменилось, возникает конфликт.

**Запись задач.** Отдельный `TaskWritingController` регистрируется при `didgeridoo.tasks.http.writes-enabled=true`. Он использует `TaskWriteSecurity` для проверки сессии и CSRF перед вызовом сервисов задач. Требования к подключению описаны в [ограничениях](#limits).

| Где искать | Что там находится |
| --- | --- |
| [tasks](src/main/java/io/github/vijteam/didgeridoo/tasks) | Карточки, статусы, назначения, теги и история изменений |
| [spaces](src/main/java/io/github/vijteam/didgeridoo/spaces) и [identity](src/main/java/io/github/vijteam/didgeridoo/identity) | Пространства, роли участников и справочник пользователей |
| [workflows](src/main/java/io/github/vijteam/didgeridoo/workflows) | Создание пространства вместе с владельцем и начальными статусами |
| [Миграции Flyway](src/main/resources/db/migration) | Схема PostgreSQL |
| [Тесты](src/test) и [справочник разработчика](docs/development.md) | Проверки контроллеров и сервисов, запуск через Maven или IDE, форматирование и детали реализации |
