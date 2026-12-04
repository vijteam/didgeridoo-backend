<a name="top"></a>

[Фронтенд на TypeScript — запуск демо и подключение к API](frontend/README.md)

Система управления задачами для персональной и командной работы.

# Didgeridoo Backend

Сервер для команд, которые ведут задачи в отдельных рабочих пространствах. У задачи есть статус, исполнитель и история изменений. По ним можно узнать, кто сейчас отвечает за работу и когда она перешла на следующий этап. Проект в разработке.

[![Java 25](docs/badges/java-25.svg)](pom.xml)
[![Spring Boot](docs/badges/spring-boot.svg)](pom.xml)
[![Web MVC](docs/badges/web-mvc.svg)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskReadingController.java)
[![Spring Modulith](docs/badges/spring-modulith.svg)](src/test/java/io/github/vijteam/didgeridoo/ModularityTest.java)
[![Spring Security](docs/badges/spring-security.svg)](src/main/java/io/github/vijteam/didgeridoo/infrastructure/internal/security/ApiSessionSecurity.java)

[![PostgreSQL 17](docs/badges/postgresql-17.svg)](compose.yaml)
[![Spring Data JPA](docs/badges/spring-data-jpa.svg)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/repository/TaskRepository.java)
[![Flyway](docs/badges/flyway.svg)](src/main/resources/db/migration)
[![JDBC](docs/badges/jdbc.svg)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/repository/JdbcSpaceCreationRequests.java)
[![Транзакции](docs/badges/transactions.svg)](src/main/java/io/github/vijteam/didgeridoo/workflows/internal/service/SpaceCreationWorkflow.java)

[![REST API](docs/badges/rest-api.svg)](#api)
[![CSRF](docs/badges/csrf.svg)](src/main/java/io/github/vijteam/didgeridoo/infrastructure/internal/security/ApiSessionSecurity.java)
[![JSON](docs/badges/json.svg)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskRequestParserTest.java)
[![История задач](docs/badges/task-history.svg)](src/main/java/io/github/vijteam/didgeridoo/tasks/internal/service/TaskHistoryService.java)
[![Теги задач](docs/badges/task-tags.svg)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/service/TaskTagTest.java)

[![Docker Compose](docs/badges/docker-compose.svg)](compose.yaml)
[![Maven Wrapper](docs/badges/maven-wrapper.svg)](mvnw)
[![Spotless](docs/badges/spotless.svg)](pom.xml)
[![Testcontainers](docs/badges/testcontainers.svg)](src/test/java/io/github/vijteam/didgeridoo/tasks/internal/controller/TaskReadingHttpPersistenceTest.java)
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

Для регистрации и смены пароля заполните локальный каталог диапазонов [Pwned Passwords](https://haveibeenpwned.com/cli) файлами `PREFIX.txt` со строками `SUFFIX:COUNT`. Для запуска Java на хосте задайте `DIDGERIDOO_PWNED_PASSWORDS_DIR`. Для Compose задайте `DIDGERIDOO_PWNED_PASSWORDS_SOURCE` абсолютным путём к каталогу. Контейнер подключает его только для чтения. При отсутствии нужного диапазона обязательная проверка возвращает `503 SERVICE_UNAVAILABLE`.

Для отправки кодов укажите `ACCOUNT_TOKEN_HMAC_KEY` со случайным ключом в Base64 длиной от 32 байт до кодирования. В локальном Compose письма доступны в Mailpit на `http://localhost:8025`. Хранилище аватаров использует постоянный том `avatar_data`. Если приложение доступно по другому адресу, задайте `AVATAR_PUBLIC_BASE_URL`.

На свежей базе можно проверить маршрут списка задач без тестовых аккаунтов. Отправьте запрос с примером UUID пространства:

```bash
curl -i http://localhost:8080/api/v1/spaces/00000000-0000-0000-0000-000000000001/tasks
```


Интеграционные тесты используют **Testcontainers** для автоматического запуска PostgreSQL в Docker.

Для их выполнения достаточно запущенного Docker. Отдельно запускать базу данных через `docker compose up -d postgres` не требуется.

Тестовый контейнер создаётся автоматически и удаляется после завершения тестов.

### Хранение задач

Миграция V4 создаёт только таблицы модуля tasks: `task_statuses`, `tasks` и `task_changes`. JPA-сущности и репозитории задач/статусов находятся в `tasks.internal`. Flyway обновляет схему, Hibernate проверяет её через `ddl-auto: validate`.

V10 связывает статусы и задачи с существующим пространством. Исполнитель задачи должен иметь членство в этом же пространстве. PostgreSQL проверяет внешние ключи, приложение проверяет роль участника. Перед удалением членства workflow снимает назначения и записывает историю в той же транзакции.

Перед обновлением старой базы с V9 проверьте, что у каждой строки `task_statuses` и `tasks` есть родительская строка `spaces`, а для каждой задачи с исполнителем существует пара `(space_id, assignee_user_id)` в `space_memberships`. При нарушении PostgreSQL откатит V10 и сохранит исходные записи. После восстановления связей по данным проекта миграцию можно повторить. Для старых локальных баз с другой историей V3 используйте отдельную базу и сохраните исходный том.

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

## Задачи и пространства

Все маршруты ниже используют префикс `/api/v1`. Для запросов нужна действующая сессия Spring Security. Изменяющие запросы требуют CSRF-токен. Сервер получает пользователя из сессии и проверяет его роль в конкретном пространстве. Внешний вход, выдачу CSRF и завершение сессий предоставляет Identity.

### Задачи и назначения

Относительные пути в таблице начинаются с `/spaces/{spaceId}/tasks`.

| Метод и путь | Действие |
|---|---|
| `POST` | Создать задачу. Обязателен `title`. По умолчанию используются начальный статус, приоритет MEDIUM и выключенное право исполнителя на редактирование. |
| `GET`, `GET /{taskId}` | Прочитать список или карточку. Участники всех трёх ролей видят задачи своего пространства. |
| `PATCH /{taskId}` | Изменить переданные поля. Владелец и создатель с ролью MEMBER управляют содержанием и флагом `assigneeCanEdit`. Назначенный участник может менять содержание при включённом флаге. |
| `DELETE /{taskId}?confirm=true` | Удалить задачу вместе с историей и связями тегов. Требуется роль OWNER или авторство с действующей ролью MEMBER. |
| `PUT /{taskId}/status` | Сменить статус с проверкой прав в пространстве. Назначение сохраняется. |
| `PUT /{taskId}/assignment` | Владелец назначает исполнителя с ролью MEMBER или OWNER. Источник назначения — DIRECT. |
| `POST /{taskId}/claims`, `DELETE /{taskId}/assignment` | Взять свободную задачу или снять назначение с проверкой прав. Для прежних клиентов доступны POST и DELETE на `/{taskId}/claim`. |
| `GET /{taskId}/changes` | Страница истории CREATED/UPDATED с автором, временем и прежними и новыми значениями. |

Запись задачи и её истории выполняется в одной транзакции. Повтор записи прежнего значения сохраняет историю и `updatedAt`. После удаления аккаунта запись истории сохраняется, ссылка на удалённого автора становится пустой. Параметр `didgeridoo.tasks.http.writes-enabled=false` отключает контроллер базовых операций записи задач.

### Бэклог, канбан и календарь

`GET /spaces/{spaceId}/tasks` показывает одно пространство. `GET /tasks` объединяет доступные пользователю пространства. Права применяются перед подсчётом и пагинацией. Параметр `view` принимает `backlog`, `kanban` или `calendar`. В общем канбане задача попадает в DONE по конечному статусу своего пространства. Пустые колонки сохраняются, идентификаторы в них относятся к текущей странице.

Параметр `q` ищет текст в названии и описании. Доступны фильтры `assigneeId`, `statusId`, `tagId` или `tagIds` через запятую. При нескольких тегах задача должна содержать каждый из них. Сортировка `sort` принимает `created`, `deadline` или `status`. Размер страницы `size` от 1 до 100, отсчёт `page` с нуля.

Границы `deadlineFrom` и `deadlineUntil` задаются со смещением UTC. Начало включено, конец исключён. Для `deadlinePeriod=today` и `week` передайте `zoneId`, например `Europe/Moscow`. Неделя начинается в понедельник. Календарь показывает задачи с дедлайном. При сортировке списка по дедлайну задачи без даты идут последними.

### Статусы и теги

Владелец создаёт и переименовывает статусы и теги через `/spaces/{spaceId}/statuses` и `/spaces/{spaceId}/tags`. Порядок статусов задаёт `PUT /spaces/{spaceId}/status-order`. При создании пространства общий workflow создаёт членство OWNER и крайние статусы INITIAL и FINAL в одной транзакции. Начальный и конечный статусы остаются на краях.

Перед удалением промежуточного статуса или тега запросите `GET /deletion-impact` относительно его карточки. Передайте полученное `affectedCount` в DELETE того же объекта. Сервер повторно сверяет число под блокировкой. Задачи удаляемого статуса переходят в INITIAL, удаляемый тег снимается с задач. История записывается в той же транзакции.

### Удаление пространства и аккаунта

`DELETE /spaces/{spaceId}?confirmed=true` удаляет пространство по явному подтверждению действующего владельца. Workflow очищает задачи, историю, статусы, теги, приглашения и участия. Ошибка откатывает всю операцию.

Для удаления аккаунта Identity вызывает `AccountDeletionWorkflow.deleteAfterReauthentication` внутри транзакции READ COMMITTED после проверки текущего пароля. Workflow решает судьбу каждого пространства, передаёт роль владельца сначала MEMBER, затем GUEST по времени вступления и ID, освобождает назначения и вызывает переданные Identity операции блокировки и удаления записи аккаунта. Identity отвечает за проверку сессии и CSRF на внешнем маршруте и за отзыв всех сессий после фиксации транзакции.

### Переименование пространства

Владелец переименовывает пространство через `PATCH /api/v1/spaces/{spaceId}` с JSON `{"name":"Новое название"}`, действующей сессией и CSRF-токеном. Ответ `200 OK` содержит карточку пространства. Имя нормализуется по тем же правилам, что при создании. Повтор с тем же нормализованным именем сохраняет `updatedAt`.

Для участника без роли OWNER возвращается `403 FORBIDDEN`, для постороннего и неизвестного пространства — `404 NOT_FOUND`. Изменение имени и проверка актуальной роли выполняются под той же блокировкой пространства, что и смена роли.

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

