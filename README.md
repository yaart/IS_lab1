# IS-Lab2 — HumanBeing (Spring Boot + React)

Лабораторная работа №2: развитие проекта ЛР1. Сохранены CRUD, пагинация,
фильтры и сортировка, специальные операции, проверка связей при удалении,
валидация и WebSocket-синхронизация; добавлены JWT-аутентификация
(Spring Security) с ролями, JSON-импорт с историей, уникальность имён в бизнес-логике,
оптимистическая блокировка (`@Version`), конкурентная обработка, тесты на
PostgreSQL и нагрузочные сценарии JMeter.

Подробное описание решений и замеров: [`docs/lab2.md`](docs/lab2.md).
Сценарии и результаты JMeter: [`jmeter/README.md`](jmeter/README.md).
Пошаговая демонстрация: [`demo/demo-script.md`](demo/demo-script.md).

## Стек

- Java 17, Spring Boot 3.4.4 (Web, Data JPA, Validation, WebSocket)
- `spring-boot-starter-security` (JWT HS256) + `io.jsonwebtoken`, `BCryptPasswordEncoder`
- PostgreSQL
- React 18 + MUI + Vite (собранный фронтенд лежит в `src/main/resources/static`)
- JUnit 5, Apache JMeter 5.6.3 (проверено на этой версии)

## Быстрый старт

### 1. База данных

```bash
docker compose up -d
```

PostgreSQL будет доступен на `localhost:5433` (БД `studs`, пользователь
`myuser`, пароль `mypassword` — dev-значения из `docker-compose.yml` и
`application-dev.yml`). Можно использовать и podman-контейнер с теми же
параметрами.

Для интеграционных тестов нужна отдельная БД `studs_test` в том же
PostgreSQL:

```bash
docker compose exec postgres psql -U myuser -d postgres -c 'CREATE DATABASE studs_test;'
```

### 2. Приложение

```bash
# dev-профиль: PostgreSQL localhost:5433/lab3, порт 18131
mvn spring-boot:run -Dspring-boot.run.profiles=dev

# или через собранный JAR
mvn -DskipTests package
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev
```

Приложение откроется на <http://localhost:18131>. Профиль по умолчанию
(`application.yml`) слушает порт `18131` и ожидает переменные окружения
`POSTGRES_URL`, `POSTGRES_USERNAME`, `POSTGRES_PASSWORD`.

Изоляция критичных транзакций задаётся свойством
`app.tx.critical-isolation` (по умолчанию `SERIALIZABLE`):

```bash
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev \
  --app.tx.critical-isolation=READ_COMMITTED
```

или переменной окружения `APP_TX_CRITICAL_ISOLATION=READ_COMMITTED`.
Допустимые значения: `SERIALIZABLE`, `READ_COMMITTED`.

### 3. Фронтенд

Готовый фронтенд раздаётся приложением из `src/main/resources/static`.
Пересборка:

```bash
cd frontend
npm ci
npm run build
```

Dev-сервер Vite (`npm run dev`, порт 3000) проксирует `/api` и `/ws` на
`http://localhost:18131`.

### 4. Тесты

Тесты используют test-профиль и PostgreSQL (`localhost:5433/studs_test`,
пользователь `myuser`/`mypassword`); H2 не используется.

```bash
mvn test
```

Параметры подключения можно переопределить переменными
`TEST_POSTGRES_URL`, `TEST_POSTGRES_USERNAME`, `TEST_POSTGRES_PASSWORD`.
В тестовом профиле `ddl-auto: create-drop`, поэтому схема создаётся заново
на каждый запуск. Покрытие:

- `AuthIntegrationTest` — 401 без токена и с подделанным JWT, выдача `token`
  при логине, `/me` по заголовку `Authorization`, logout на клиенте,
  отсутствие `passwordHash` в JSON, публичный `/ws/info`;
- `CrudUniquenessVersionIntegrationTest` — нормализация и уникальность имён,
  переиспользование `Car`, версии при update/delete, `409 DUPLICATE_NAME` /
  `409 STALE_OBJECT`, запрет удаления при связанных координатах/машине,
  специальная операция transfer-to-lada;
- `ImportIntegrationTest` — успешный импорт, дубли в файле и БД, лимит
  100 ошибок + `totalErrors`, UTF-8/Content-Type/10 МБ, атомарность,
  история после отката, роли USER/ADMIN, `addedCount` только у SUCCESS,
  перевод зависшего `IN_PROGRESS` в `FAILED` при старте, а также
  предпросмотр JSON без побочных эффектов (валидный файл, синтаксическая
  ошибка, ошибки полей, конфликт имени с БД, неверный Content-Type);
- `ConcurrencyIntegrationTest` — конкурентное создание с одинаковым именем,
  конкурентное создание с одинаковым именем машины, конкурентные
  update/delete по одной версии, конкурентный импорт одного файла;
- `ImportParserTest` — юнит-тесты парсера и ограничений;
- `ImportWebSocketIntegrationTest` — публичный WebSocket без авторизации
  и ровно одно событие `{changeType:"IMPORTED", importId, count}` после
  успешного импорта.

## Учётные записи

Создаются при старте (`StartupDataInitializer`), если ещё не существуют.
Пароли хранятся только в виде BCrypt-хэшей и не возвращаются API.

| Логин | Пароль по умолчанию | Роль |
|-------|---------------------|------|
| `admin` | `admin123` | ADMIN |
| `admin2` | `admin123` | ADMIN |
| `user1` | `user123` | USER |
| `user2` | `user123` | USER |

Пароли можно переопределить переменными `APP_ADMIN_PASSWORD` и
`APP_USER_PASSWORD`. Это демонстрационные значения для локального запуска.

## Аутентификация и роли

- JWT + Spring Security, stateless (без серверных сессий и CSRF):
  `POST /api/auth/login` (JSON `{username, password}`) →
  `200 {"token": "<jwt>", "expiresIn": <сек>, "user": {id, username, role}}`;
  неверные данные → `401`.
- Дальнейшие запросы идут с заголовком `Authorization: Bearer <token>`;
  токен подписан HS256 секретом `APP_JWT_SECRET` (по умолчанию — dev-значение)
  и живёт `APP_JWT_EXPIRATION_SECONDS` секунд (по умолчанию 28800).
- `POST /api/auth/logout` → `204` (JWT stateless: клиент просто удаляет токен).
- `GET /api/auth/me` → текущий пользователь или `401`.
- Все `/api/**`, кроме `/api/auth/login`, требуют аутентификации;
  отсутствующий или недействительный токен → `401`.
- `ADMIN` видит всю историю импорта, `USER` — только свои операции;
  обращение USER к чужой операции возвращает `403`. Проверка выполняется
  на сервере.
- WebSocket `/ws` (SockJS + STOMP) публичный, без авторизации.

## Импорт JSON

`POST /api/imports` — `multipart/form-data`, поле `file`, только JSON
(`application/json` или `application/*+json`, UTF-8). Ограничения: файл
≤ 10 МБ, от 1 до 10 000 записей `humans`. Формат корня:

```json
{
  "humans": [
    {
      "name": "Иван Примеров",
      "coordinates": { "x": 10.5, "y": -100.0 },
      "realHero": true,
      "hasToothpick": false,
      "car": { "name": "Lada Kalina" },
      "mood": "CALM",
      "impactSpeed": 100.25,
      "weaponType": "PISTOL"
    }
  ]
}
```

Проверка файла без сохранения: `POST /api/imports/preview`
(`multipart/form-data`, поле `file`) возвращает `200` и JSON
`{valid, totalRows, validRows, addedCount, rows, errors, totalErrors, message}`:
`rows` содержит до 50 разобранных строк, `errors` — до 100 ошибок
(включая синтаксические ошибки JSON, ошибки полей и конфликты имён с БД),
история импорта и бизнес-таблицы при этом не изменяются. В UI предпросмотр
запускается автоматически после выбора файла, а кнопка «Импортировать»
активна только для файла, прошедшего проверку. На маленьких экранах
(до `md`) памятка по формату скрыта, а вкладки в шапке прокручиваются.

Особенности:

- импорт атомарный (all-or-nothing), выполняется в критичной транзакции;
- ошибки возвращаются по строкам и полям (`row`, `field`, `message`):
  в ответе до 100 ошибок, полное количество — в `totalErrors`; строка 0
  означает ошибку уровня файла;
- имена героев уникальны без учёта регистра и крайних пробелов; машины
  с одинаковым именем переиспользуются;
- `id` и `creationDate` в файле запрещены, неизвестные поля отклоняются;
- числа только в обычной десятичной записи (без экспоненты), не более
  2 знаков после запятой; `x ≤ 256`, `y > -533`, `impactSpeed ≤ 738`;
- история импорта (`import_operation`) создаётся в `REQUIRES_NEW` и
  сохраняется даже при откате импорта; операция получает `IN_PROGRESS`,
  затем `SUCCESS` или `FAILED`; при старте приложения зависшие
  `IN_PROGRESS` переводятся в `FAILED`;
- `GET /api/imports?page=&size=` — история (пагинация, фильтрация по роли),
  `GET /api/imports/{id}` — детали операции; DTO не содержит `passwordHash`,
  `addedCount` заполнен только для `SUCCESS`;
- после успешного импорта отправляется одно WebSocket-событие в
  `/topic/entities`: `{"changeType":"IMPORTED","importId":...,"count":...}`.

Примеры файлов: `demo/import-valid.json` и `demo/import-invalid.json`;
шаблон в UI: `static/samples/import-example.json`.

## Уникальность, версии и конкурентность

- Уникальность `HumanBeing.name` и `Car.name` обеспечивается только
  бизнес-логикой: в БД нет `UNIQUE`-ограничений на эти имена.
- Нормализация имён: `trim` + `lower(Locale.ROOT)`. При совпадении имени
  машины существующая `Car` переиспользуется; от гонки защищает
  транзакционный advisory-lock PostgreSQL.
- `HumanBeing` содержит `@Version` (`version`, `@ColumnDefault("0")`),
  чтобы существующая БД от ЛР1 не требовала очистки. `POST` возвращает
  `201` и `version: 0`.
- `PUT /api/human-beings/{id}` требует поле `version` в JSON-теле;
  `DELETE /api/human-beings/{id}?version=N` требует query-параметр
  `version`. Отсутствующая или устаревшая версия → `409` с кодом
  `STALE_OBJECT`; успешный update увеличивает версию ровно на 1.
- Критичные транзакции (создание с проверкой уникальности и импорт)
  по умолчанию `SERIALIZABLE`; конфликт сериализации PostgreSQL (40001)
  приводит к повторам с небольшой задержкой, а после исчерпания попыток —
  к `409 SERIALIZATION_CONFLICT`. Значение настраивается для эксперимента
  через `app.tx.critical-isolation`.
- Обычные update/delete работают в `READ_COMMITTED`: update защищён
  `@Version`; delete дополнительно блокирует строки (`PESSIMISTIC_WRITE`)
  героя, координат и машины и проверяет, что они не используются другими
  объектами. Конфликт версий → `409`, попытка удалить используемые
  координаты/машину → `400`.
- Дубль имени при create/update/import → `409 DUPLICATE_NAME`.

## HTTP API (кратко)

| Метод и путь | Назначение |
|---|---|
| `POST /api/auth/login` | вход, выдача JWT |
| `POST /api/auth/logout` | выход (удаление токена на клиенте) |
| `GET /api/auth/me` | текущий пользователь |
| `GET /api/human-beings` | список: `page`, `size`, `sortBy`, `sortDir`, `filterName`, `filterMood`, `filterWeaponType`, `filterCarName` |
| `GET /api/human-beings/{id}` | получение объекта |
| `POST /api/human-beings` | создание (`201`), проверка уникальности имени |
| `PUT /api/human-beings/{id}` | обновление с `version` |
| `DELETE /api/human-beings/{id}?version=N` | удаление с проверкой версии и связей |
| `POST /api/imports` | импорт JSON (multipart, поле `file`) |
| `POST /api/imports/preview` | проверка JSON-файла без сохранения (multipart, поле `file`) |
| `GET /api/imports` | история импорта (пагинация, по роли) |
| `GET /api/imports/{id}` | детали операции импорта |
| `GET /api/cars`, `GET /api/coordinates` | справочники для UI |
| `/api/special-operations/...` | спецоперации ЛР1 (подсчёты, удаление без зубочистки, пересадка на Lada Kalina) |

Основные коды ошибок: `400` — валидация/бизнес-ошибка/ссылки при удалении,
`401` — нет аутентификации, `403` — чужая история импорта, `404` — объект
не найден, `409` — дубль имени / устаревшая версия / конфликт сериализации
(`code`: `DUPLICATE_NAME`, `STALE_OBJECT`, `SERIALIZATION_CONFLICT`),
`413` — файл больше 10 МБ, `415` — неподходящий Content-Type.

## WebSocket

- Endpoint `/ws` (SockJS + STOMP), публичный.
- `/topic/entities` — события сущностей `{id, changeType, specialOperation}`
  (`CREATED`/`UPDATED`/`DELETED`) и bulk-событие импорта
  `{changeType:"IMPORTED", importId, count}`;
- `/topic/editing` — статус редактирования (как в ЛР1);
- `/topic/special-operations` — события специальных операций.

События публикуются только после коммита транзакции
(`@TransactionalEventListener(AFTER_COMMIT)`).

## JMeter и демо

```bash
demo/reset-demo.sh
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev
jmeter -n -t jmeter/lab2.jmx -l jmeter/results/serializable.jtl \
  -j jmeter/results/serializable.log
```

Сценарии A–F, параметры запуска и реальные результаты прогонов при
`SERIALIZABLE` и `READ_COMMITTED` описаны в [`jmeter/README.md`](jmeter/README.md)
и [`docs/lab2.md`](docs/lab2.md). Сырые результаты JMeter (`*.jtl`,
`jmeter/results/`) в репозиторий не коммитятся.
