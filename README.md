# Diploma Project — «вовремя»

Веб-сервис прогноза цен на авиабилеты: React-интерфейс, Spring Boot API и PostgreSQL. Прогноз считает отдельный сервис `diploma_ml` (LightGBM). Каталог маршрутов и демо-пользователь создаются при первом старте, пока таблица маршрутов пуста.

```
Browser → Frontend :5173
Frontend /api → Backend :8080 → PostgreSQL :5432 (на хосте)
Backend :8080 → ML-сервис :8000 (репозиторий diploma_ml)
```

Каталога `ml-service` в этом репозитории нет. Если ML не запущен или недоступен, котировка отвечает 503, интерфейс показывает плашку «Ведутся технические работы». Локальный `ForecastCalculator` используется только при сиде демо-истории, не как запасной прогноз.

Адрес ML: `APP_ML_BASE_URL` (по умолчанию `http://localhost:8000`). В Docker Compose бэкенд ходит на `http://host.docker.internal:8000`. Выключение: `APP_ML_ENABLED=false`.

## Требования

- PostgreSQL 16+ на хосте: `localhost:5432`, база и пользователь `vovremya`
- для запуска в контейнерах: Docker Desktop
- для запуска без Docker: JDK 21, Node.js 22
- запущенный `diploma_ml` на порту 8000 (иначе страницы прогноза откроются, но котировка будет недоступна)

## База данных

В `psql` (или другом клиенте под суперпользователем):

```sql
CREATE USER vovremya WITH PASSWORD 'vovremya';
CREATE DATABASE vovremya OWNER vovremya;
```

Схема создаётся Hibernate (`ddl-auto=update`) при старте бэкенда.

В Docker Compose JDBC **задан явно** (`host.docker.internal:5432`, пользователь и пароль `vovremya`). Переменные `DB_*` из `.env` контейнер не использует. Для `bootRun` без Docker Spring читает `DB_*` из корневого `.env`.

Если контейнер бэкенда не подключается к Postgres, разрешите входящие соединения к `localhost:5432` (в т.ч. с `host.docker.internal`).

## Конфигурация

Создайте `.env` в корне репозитория (Compose подставляет его в контейнер бэкенда; `bootRun` из `backend/` читает `../.env`):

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

Если заданы `APP_DEMO_EMAIL` и `APP_DEMO_PASSWORD`, при первом старте создаётся демо-аккаунт и подписки SVO→AER / SVO→KZN. Повторно сид не выполняется, если в базе уже есть маршруты или такой email.

## Запуск в Docker

1. Поднимите PostgreSQL и `diploma_ml` на хосте.
2. Из корня репозитория:

```powershell
docker compose up -d --build
```

- Интерфейс: http://localhost:5173 (nginx в контейнере, порт 80 проброшен на 5173; `/api` проксируется на бэкенд)
- API: http://localhost:8080
- OpenAPI: http://localhost:8080/swagger-ui.html

Остановка: `docker compose down`.

## Запуск без контейнеров

1. Поднимите PostgreSQL и `diploma_ml`.
2. Заполните корневой `.env`.
3. Бэкенд:

```powershell
cd backend
.\gradlew.bat bootRun
```

4. Фронт (второе окно):

```powershell
cd frontend
npm install
npm run dev
```

Vite проксирует `/api` на `http://localhost:8080`. Интерфейс: http://localhost:5173.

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
