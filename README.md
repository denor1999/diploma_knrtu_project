# Diploma Project — «вовремя»

Веб-сервис прогноза цен на авиабилеты: React-интерфейс, Spring Boot API и PostgreSQL. Прогноз считает отдельный сервис `diploma_ml` (LightGBM). PostgreSQL стоит на хосте и в образы не входит. До первого старта бэкенда база пустая: таблицы и демо-строки создаёт само приложение. Дампа и SQL-скриптов в репозитории нет.

```
Browser → Frontend :5173
Frontend /api → Backend :8080 → PostgreSQL :5432 (на хосте)
Backend :8080 → ML-сервис :8000 (репозиторий diploma_ml)
```

Каталога `ml-service` в этом репозитории нет. Если ML не запущен или недоступен, котировка отвечает 503, интерфейс показывает плашку «Ведутся технические работы». Локальный `ForecastCalculator` используется только при сиде демо-истории, не как запасной прогноз.

Адрес ML: `APP_ML_BASE_URL` (по умолчанию `http://localhost:8000`). В Docker Compose бэкенд ходит на `http://host.docker.internal:8000`. Выключение: `APP_ML_ENABLED=false`.

## Требования

- PostgreSQL 16+ на хосте: `localhost:5432`, база и пользователь `vovremya`
- Docker Desktop
- запущенный `diploma_ml` на порту 8000 (иначе страницы прогноза откроются, но котировка будет недоступна)

## База данных

Стороннему стенду нужен свой PostgreSQL 16+ на порту 5432. Вручную создаётся только пустая база и роль. Схему, каталог маршрутов и демо-данные бэкенд записывает при первом старте.

### Что создать вручную

В `psql` под суперпользователем (`postgres`):

```sql
CREATE USER vovremya WITH PASSWORD 'vovremya';
CREATE DATABASE vovremya OWNER vovremya;
```

Пароль должен быть именно `vovremya`. В `docker-compose.yml` JDBC задан константой (`host.docker.internal:5432`, пользователь и пароль `vovremya`) и перекрывает `DB_*` из `.env`.

Расширения и ручной DDL не нужны. Владельцу базы хватает прав, чтобы Hibernate создал таблицы (`spring.jpa.hibernate.ddl-auto=update`).

Контейнер ходит на хост через `host.docker.internal`, и Postgres часто видит это соединение не с `127.0.0.1`. Иначе бэкенд стартует, но до базы не доходит.

- В `postgresql.conf`: `listen_addresses` включает адрес, на котором сервер принимает TCP (для локального стенда обычно `localhost` или `*`).
- В `pg_hba.conf` есть строка на базу `vovremya` и пользователя `vovremya` не только для loopback, например `host vovremya vovremya 0.0.0.0/0 scram-sha-256`. На своём компьютере правило можно сузить до подсети Docker.

После правки перезапустите службу PostgreSQL. Проверка с хоста — до старта бэкенда список таблиц пустой:

```powershell
psql "postgresql://vovremya:vovremya@localhost:5432/vovremya" -c "\dt"
```

### Что появляется после первого старта бэкенда

Четыре таблицы, без отдельной загрузки:

| Таблица | Назначение |
| --- | --- |
| `users` | Учётки. Пароль хранится как bcrypt |
| `flight_routes` | Каталог пар аэропортов и расстояние |
| `subscriptions` | Подписки пользователя: цель по цене и дата вылета |
| `forecasts` | Сохранённые прогнозы |

Порядок такой.

1. `DemoUserSeeder`. Если `APP_DEMO_EMAIL` и `APP_DEMO_PASSWORD` непустые и такого email ещё нет, создаётся одна строка в `users`: имя из `APP_DEMO_NAME`, роль `user`.
2. `CatalogSeeder` выполняется только пока `flight_routes` пуста:
   - четыре внутренних маршрута из SVO — AER (1360 км), KZN (720), KGD (1090), LED (635);
   - если демо-пользователь уже есть: подписки SVO→AER (цель 7900 ₽) и SVO→KZN (4800 ₽), обе активны, дата вылета — сегодня плюс два месяца (`Europe/Moscow`);
   - две строки истории прогноза этому пользователю: SVO→AER и SVO→KGD на ту же дату. Цифры считает локальный `ForecastCalculator`, не `diploma_ml`.

Повторный старт каталог не дополняет. Если первый запуск прошёл без `APP_DEMO_*`, маршруты уже лежат в базе, и подписки с историей при следующем старте не создадутся — появится только учётка, если email ещё свободен. Полное демо: прописать `APP_DEMO_*` до первого запуска или заново создать пустую базу.

`GET /api/forecasts/quote` в эти таблицы не пишет: котировка уходит в ML. DME и VKO есть в форме поиска, в сиде маршрутов их нет. Строка `flight_routes` для новой пары появляется при сохранении прогноза.

## Конфигурация

Корневой `.env` нужен до первого старта бэкенда: из него берётся демо-учётка. Compose передаёт файл в контейнер бэкенда (`env_file`).

Подключение контейнера к Postgres этот файл не меняет: его перекрывают `SPRING_DATASOURCE_*` в `docker-compose.yml`. Адрес ML в Compose тоже перекрыт (`http://host.docker.internal:8000`). `APP_DEMO_*` из `.env` контейнер использует.

```
DB_URL=jdbc:postgresql://localhost:5432/vovremya
DB_USERNAME=vovremya
DB_PASSWORD=vovremya
APP_DEMO_NAME=Demo User
APP_DEMO_EMAIL=demo@example.com
APP_DEMO_PASSWORD=ChangeMe123
APP_ML_ENABLED=true
APP_ML_BASE_URL=http://localhost:8000
```

Войдите тем email и паролем, которые были в `.env` в момент первого старта, а не примером из этого файла, если вы его поменяли.

## Запуск в Docker

1. Поставьте PostgreSQL на хост и создайте пустую базу `vovremya` (раздел «База данных»). Образ Postgres Compose не поднимает.
2. Пропишите в корневом `.env` `APP_DEMO_*` — до первого старта бэкенда, иначе демо-подписки не появятся.
3. Запустите `diploma_ml` на хосте, порт 8000.
4. Из корня репозитория:

```powershell
docker compose up -d --build
```

- Интерфейс: http://localhost:5173 (nginx в контейнере, порт 80 проброшен на 5173; `/api` проксируется на бэкенд)
- API: http://localhost:8080
- OpenAPI: http://localhost:8080/swagger-ui.html

Остановка: `docker compose down`.

## Проверка

Дата вылета должна быть **строго позже сегодняшнего дня** (часовой пояс `Europe/Moscow`). Иначе API отвечает 400.

Подставьте email и пароль из своего `.env`:

```powershell
curl "http://localhost:8080/api/forecasts/quote?from=SVO&to=AER&date=2027-03-15"
curl -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" -d "{\"email\": \"demo@example.com\", \"password\": \"ChangeMe123\"}"
```

Без ML первая команда вернёт 503.

Тесты бэкенда (H2, PostgreSQL не нужен, ML выключен — `app.ml.enabled=false`, котировка с будущей датой отвечает 503):

```powershell
cd backend
.\gradlew.bat test
```

## Страницы

| Путь | Назначение |
| --- | --- |
| `/` | Поиск рейса (откуда / куда / дата) |
| `/forecast` | Прогноз цены, факторы, график |
| `/routes` | Подписки пользователя |
| `/routes/new` | Новая подписка на маршрут |
| `/login`, `/register` | Вход и регистрация |
| `/privacy` | Политика конфиденциальности |

Демо-каталог: SVO → AER, KZN, KGD, LED. В форме поиска также можно выбрать DME и VKO.

## API

Базовый префикс `/api`. Те же пути продублированы без `/api` (`/auth/login`, `/forecasts/quote`, …).

| Метод | Путь | Назначение |
| --- | --- | --- |
| POST | `/api/auth/register` | Регистрация |
| POST | `/api/auth/login` | Вход |
| GET | `/api/routes` | Список маршрутов (`?from=&to=` — фильтр) |
| GET | `/api/routes/{id}` | Один маршрут |
| GET | `/api/forecasts/quote` | Котировка без сохранения (`from`, `to`, `date`; без даты — завтра) |
| POST | `/api/forecasts` | Сохранить прогноз (`from`, `to`, `date`, `userId`) |
| GET | `/api/forecasts` | История запросов (`userId`, не больше 8 записей) |
| GET | `/api/forecasts/{id}` | Один прогноз |
| GET | `/api/subscriptions` | Подписки (`userId`) |
| POST | `/api/subscriptions` | Создать подписку (`userId`, `from`, `to`, `date`, `target`) |
| PATCH | `/api/subscriptions/{id}` | Включить / выключить (`active`) |
| DELETE | `/api/subscriptions/{id}` | Удалить подписку |

`rec` — `buy` или `wait`. Подписка хранит целевую цену `target` (от 1000 ₽) и дату вылета. Бэкенд запрашивает котировку через `POST /api/v1/forecast` у `diploma_ml`.
