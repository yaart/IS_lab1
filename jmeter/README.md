# Нагрузочное тестирование (Apache JMeter)

Планы: `jmeter/lab2.jmx` (сценарии ЛР2: JWT/роли, гонки имён, оптимистическая
блокировка, конкурентный импорт) и `jmeter/lab3.jmx` (ЛР3: параллельный
импорт с 2PC, L2-кэш, инъекция отказов). Ниже описаны оба плана.

## ЛР2: сценарии A–F (`jmeter/lab2.jmx`)

План `jmeter/lab2.jmx` проверяет JWT-аутентификацию (логин → токен →
заголовок `Authorization: Bearer`), уникальность
имён в бизнес-логике, переиспользование `Car`, оптимистическую блокировку
(`@Version`), конкурентное удаление и JSON-импорт с историей.

## Требования

- Java 17 и PostgreSQL (dev-профиль приложения: `localhost:5433/studs`).
- Собранное приложение: `mvn -DskipTests package`.
- Apache JMeter 5.6.3 (проверено на этой версии; подойдёт 5.6.x).
- Запуск JMeter из корня репозитория `is-lab1-spring`: в плане используются
  относительные пути `jmeter/users.csv`, `demo/import-valid.json`,
  `demo/import-invalid.json`.

## Подготовка и запуск

Пользователи из `jmeter/users.csv` (демонстрационные значения по умолчанию,
совпадают с seed-пользователями приложения):

```csv
username,password,role
user1,user123,USER
user2,user123,USER
admin,admin123,ADMIN
admin2,admin123,ADMIN
```

Если пароли переопределены через `APP_ADMIN_PASSWORD`/`APP_USER_PASSWORD`,
обновите `jmeter/users.csv` и параметры `-JjmUser` / `-JjmPassword`
(по умолчанию `user1` / `user123` используются в setup-группе).

Аутентификация в плане: после каждого `POST /api/auth/login` JSON Extractor
(`$.token`) сохраняет JWT в переменную `token`, а глобальный HTTP Header
Manager добавляет `Authorization: Bearer ${token}` ко всем последующим
запросам (в том числе в конкурентных группах B–F). JWT-секрет приложения
задаётся переменной `APP_JWT_SECRET` (для dev есть значение по умолчанию).

Перед каждым прогоном БД должна быть в исходном состоянии (очищены
`import_operation, human_being, car, coordinates`; пользователи
сохраняются):

```bash
demo/reset-demo.sh
```

### Режим `SERIALIZABLE` (по умолчанию)

```bash
# терминал 1: приложение
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev

# терминал 2: сценарии
mkdir -p jmeter/results
jmeter -n -t jmeter/lab2.jmx \
  -l jmeter/results/serializable.jtl \
  -j jmeter/results/serializable.log
```

### Режим `READ_COMMITTED` (для сравнения)

```bash
demo/reset-demo.sh

# терминал 1: приложение с переопределённой изоляцией критичных транзакций
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev \
  --app.tx.critical-isolation=READ_COMMITTED

# терминал 2
mkdir -p jmeter/results
jmeter -n -t jmeter/lab2.jmx \
  -l jmeter/results/read_committed.jtl \
  -j jmeter/results/read_committed.log
```

Дополнительные параметры JMeter (необязательны):

```bash
-Jhost=localhost -Jport=18131 -JjmUser=user1 -JjmPassword=user123
```

Каталог `jmeter/results/` и файлы `*.jtl` добавлены в `.gitignore`:
сырые результаты прогонов в репозиторий не коммитятся.

## Сценарии A–F

Все группы выполняются последовательно (`TestPlan.serialize_threadgroups=true`);
потоки внутри группы стартуют синхронно через `Synchronizing Timer`.
Ассерты проверяют допустимые HTTP-коды; любой `500` или неожиданный код
считается ошибкой.

| Сценарий | Потоки | Действие | Ожидаемые коды |
|---|---|---|---|
| Setup | 1 | `Init runId`, логин `user1`, создание двух фикстур (для update и delete), сохранение их id | `200`, `201`, `201`, `201` |
| A. Аутентификация и JWT | 5 | Для пользователей из `users.csv`: `POST /api/auth/login` (выдача токена), затем `GET /api/auth/me`, `GET /api/human-beings`, `GET /api/imports`, `POST /api/auth/logout` с заголовком `Authorization: Bearer` | `200`×4 и `204` |
| B. Гонка имён `HumanBeing` | 10 | Одновременный `POST /api/human-beings` с одинаковым именем `JM Human Race <runId>` | `201` или `409` (при `SERIALIZABLE`: 1×201 и 9×409) |
| C. Гонка имён `Car` | 8 | Одновременный `POST` героев с одинаковой машиной `JM Shared Car <runId>` | `201` (все 8); в БД должна быть одна машина |
| D. Конкурентный update (`@Version`) | 10 | Одновременный `PUT /api/human-beings/<updateId>` с `version=0` | `200` или `409` (при любой изоляции: 1×200 и 9×409) |
| E. Конкурентное удаление | 10 | Одновременный `DELETE /api/human-beings/<deleteId>?version=0` | `204`, `404` или `409` (1 удаление, остальные 404) |
| F1. Конкурентный импорт JSON | 5 | Одновременный `POST /api/imports` с `demo/import-valid.json` (multipart, поле `file`, `application/json`) | `200` или `409`; при `SERIALIZABLE`: 1×200 и 4×409 |
| F2. Ошибки импорта и история | 1 | Логин, `POST /api/imports` с `demo/import-invalid.json` → `400`, `GET /api/imports` → `200` | `200`, `400`, `200` |

После прогона в БД можно проверить инварианты:

```sql
SELECT status, count(*), sum(added_count) FROM import_operation GROUP BY status;
SELECT count(*) FROM human_being WHERE name LIKE 'JM Human Race %';
SELECT count(*) FROM car WHERE name LIKE 'JM Shared Car %';
SELECT count(*) FROM human_being
 WHERE car_id IN (SELECT id FROM car WHERE name LIKE 'JM Shared Car %');
```

## Фактические результаты прогонов

Прогоны выполнены 16.12.2026 на локальной машине: OpenJDK 17.0.17,
Spring Boot 3.4.4, PostgreSQL 16.16 (podman-контейнер `islab1-db`,
порт 5433), dev-профиль на порту 18131, Apache JMeter 5.6.3. Перед каждым
прогоном БД очищалась `TRUNCATE`. Значения latency — фактические
результаты одного прогона (avg и p95 по сэмплам сценария, мс), а не
синтетические данные.

### `SERIALIZABLE`

- Всего 118 сэмплов, ошибок ассертов 0, среднее 56.4 мс, максимум 488 мс.
- A: `login/me/list/history` по 5×`200`, `logout` 5×`204`.
- B: `201`×1, `409`×9 — avg 34.6, p95 37, max 37.
- C: `201`×8 — avg 98.0, p95 237, max 237.
- D: `200`×1, `409`×9 — avg 21.8, p95 25, max 25.
- E: `204`×1, `404`×9 — avg 23.0, p95 23, max 23.
- F1: `200`×1, `409`×4 — avg 77.4, p95 88, max 88.
- F2: `400`×1, `200`×2 (login и история).
- Setup: 2×`200` (Init runId), 2×`201` (фикстуры); логины потоков — 43×`200`.
- Состояние БД после прогона: `human_being` — 13 строк, `car` — 2 строки;
  `import_operation`: 1 `SUCCESS` (`sum(added_count)=3`), 5 `FAILED`
  (невалидный файл F2 и 4 конфликтных импорта F1).

### `READ_COMMITTED`

- Всего 118 сэмплов, ошибок ассертов 0, среднее 65.5 мс, максимум 466 мс.
- A: `login/me/list/history` по 5×`200`, `logout` 5×`204`.
- B: `201`×10 — avg 25.7, p95 29, max 29.
- C: `201`×8 — avg 86.9, p95 122, max 122.
- D: `200`×1, `409`×9 — avg 46.7, p95 48, max 48.
- E: `204`×1, `404`×9 — avg 37.0, p95 38, max 38.
- F1: `200`×5 — avg 127.2, p95 159, max 159.
- F2: `400`×1, `200`×2 (login и история).
- Состояние БД после прогона: `human_being` — 34 строки, из них 10 с
  именем `JM Human Race %`; машин `JM Shared Car %` — 1, героев на ней — 8;
  `import_operation`: 5 `SUCCESS` (`sum(added_count)=15`), 1 `FAILED` (F2).

### Вывод

- При `SERIALIZABLE` критические транзакции сериализуются: в гонке
  создания героя с одинаковым именем проходит ровно один запрос
  (`201`), остальные получают `409`; импорт одного файла выполняется один
  раз (`200`), остальные — `409`. Дублей в БД нет.
- При `READ_COMMITTED` проверка уникальности в сценариях B и F1 не защищена
  от гонки check-then-insert (в БД намеренно нет `UNIQUE`-ограничений):
  10 дублей героев и 5 успешных импортов одного и того же файла. Это
  демонстрирует необходимость `SERIALIZABLE` для критичных транзакций и
  объясняет значение по умолчанию.
- `@Version` (D, E) и advisory-lock на имя машины (C) сохраняют инварианты
  в обоих режимах: одно успешное обновление/удаление, одна машина на 8
  героев.

Подробное описание реализации и контрактов — в
[`docs/lab2.md`](../docs/lab2.md).

---

## ЛР3: параллельный импорт, L2-кэш и 2PC (`jmeter/lab3.jmx`)

План `jmeter/lab3.jmx` дополняет сценарии ЛР2 и проверяет новые механизмы:

- параллельный JSON-импорт через координатор 2PC (БД + объектное
  хранилище MinIO, с локальным durable-spool как площадкой подготовки);
- параллельные чтения, прогревающие L2-кэш JPA (Ehcache) и показывающие
  ускорение повторных обращений;
- административную статистику L2-кэша (hits/misses/puts) и переключение
  AOP-логирования;
- инъекцию отказа после prepare и корректный откат (компенсацию) обоих
  участников.

### Запуск

```bash
# окружение (PostgreSQL + MinIO) и приложение
scripts/start-env.sh
demo/reset-demo.sh                    # чистит lab3 и локальный spool
java -jar target/is-lab1-1.0.0.jar --spring.profiles.active=dev   # порт 2821

# прогон
mkdir -p jmeter/results
jmeter -n -t jmeter/lab3.jmx \
  -l jmeter/results/lab3.jtl \
  -j jmeter/results/lab3.log \
  -Jhost=localhost -Jport=18131
```

### Сценарии плана

| Группа | Потоки | Действие | Ожидаемые коды |
|---|---|---|---|
| 0. Подготовка | 1 | `Init runId`, логин `user1` и `admin`, создание фикстуры для чтения | `200`×2, `201` |
| G1. Параллельный импорт | 10 | Одновременный `POST /api/imports` с `demo/import-valid.json` (SERIALIZABLE) | `200`×1, `409`×9 |
| G2. Параллельные чтения L2 | 20×5 | `GET /api/human-beings` (список) и `GET /api/human-beings/{fixtureId}` | `200` |
| H. Статистика L2 | 1 | `GET /api/admin/cache/stats`, включение AOP-логирования | `200` |
| I. Инъекция отказа 2PC | 1 | Включить `after-prepare-error` → импорт → откат; выключить; `reset` | `200`, `500`, `200`, `200` |

После прогона инварианты в БД (dev-профиль, БД `lab3`):

```sql
SELECT status, count(*), coalesce(sum(added_count),0) FROM import_operation GROUP BY status;
SELECT state, count(*) FROM storage_transaction GROUP BY state;
SELECT (SELECT count(*) FROM human_being) AS humans, (SELECT count(*) FROM car) AS cars;
```

Также доступна статистика L2-кэша:

```bash
curl -s -H "Authorization: Bearer $ADMIN_TOKEN" http://localhost:18131/api/admin/cache/stats
```

### Фактический результат прогона

Прогон выполнен 26.12.2026: OpenJDK 17, Spring Boot 3.4.4, PostgreSQL 16,
порт 18131 (helios), БД `lab3`, Apache JMeter 5.6.3. MinIO в этом
прогоне намеренно недоступен (демонстрация деградации: файл остаётся в
spool, операция `PENDING_STORAGE`).

- Всего 331 сэмпл, ошибок ассертов 0, среднее 42 мс, максимум 430 мс.
- G1: `200`×1 и `409`×9 (SERIALIZABLE сериализует критичные транзакции —
  победитель один, остальные получают конфликт уникальности).
- G2: 200×`200` (100 чтений списка и 100 чтений по id).
- H: `200`×2 (статистика и переключение логирования).
- I: включение отказа `200`, импорт с откатом `500`, выключение `200`,
  `reset` `200`.
- L2-кэш после прогона: `hits=616`, `misses=14`, `puts=8`
  (`HumanBeing`: 100/0/4; `Coordinates`: 516/14/4) — повторные чтения
  обслуживаются из кэша.
- БД: `import_operation` — 1 `PENDING_STORAGE` (`sum(added_count)=3`) и
  10 `FAILED`; `storage_transaction` — 10 `PENDING_STORAGE` и 1 `ABORTED`;
  `human_being` — 4, `car` — 1.

Подробное описание реализации ЛР3 — в [`docs/lab3.md`](../docs/lab3.md).
