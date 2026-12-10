# Diploma Project — «вовремя»

Веб-сервис прогноза цен на авиабилеты: React-интерфейс, Spring Boot API и PostgreSQL. Прогноз пока считает эвристика `ForecastCalculator`; каталог маршрутов и демо-пользователь создаются при старте.

```
Browser → Frontend :5173
Frontend /api → Backend :8080 → PostgreSQL :5432
Backend :8080 → ML-сервис :8000 (репозиторий diploma_ml, LightGBM)
```

Каталог `ml-service` из этого репозитория убран. Прогноз считает отдельный сервис `diploma_ml`. Если он не запущен, бэкенд возвращает эвристику `ForecastCalculator`. Адрес задаётся `APP_ML_BASE_URL` (по умолчанию `http://localhost:8000`, в Compose — `http://host.docker.internal:8000`).

## Требования

- Docker Desktop
- PostgreSQL 16+ на хосте (`localhost:5432`, база `vovremya`)
- для локального запуска без Docker: JDK 21, Node.js 22

Создайте `.env` в корне (Compose и Spring подхватывают его):

```
DB_URL=jdbc:postgresql://localhost:5432/vovremya
DB_USERNAME=vovremya
DB_PASSWORD=vovremya
APP_DEMO_NAME=Demo User
APP_DEMO_EMAIL=demo@example.com
APP_DEMO_PASSWORD=ChangeMe123
```

База и пользователь PostgreSQL должны совпадать с `DB_*`. Если в `.env` заданы `APP_DEMO_*`, при первом старте создаётся демо-аккаунт и подписки SVO→AER / SVO→KZN.

## Запуск

```powershell
docker compose up -d --build
```

Контейнер бэкенда ходит в PostgreSQL на хосте (`host.docker.internal:5432`).

- Интерфейс: http://localhost:5173
- API: http://localhost:8080
- OpenAPI: http://localhost:8080/swagger-ui.html

Локальный запуск без контейнеров: заполните `.env`, поднимите PostgreSQL, затем:

```powershell
cd backend
.\gradlew bootRun
```

```powershell
cd frontend
npm install
npm run dev
```

Vite проксирует `/api` на `http://localhost:8080`. Фронт: http://localhost:5173.

Тесты бэкенда (H2, без PostgreSQL):

```powershell
cd backend
.\gradlew test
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

Направления в демо-каталоге: SVO → AER, KZN, KGD, LED.

## API

| Метод | Путь | Назначение |
| --- | --- | --- |
| POST | `/api/auth/register` | Регистрация |
| POST | `/api/auth/login` | Вход |
| GET | `/api/routes` | Список маршрутов (`?from=&to=` — фильтр) |
| GET | `/api/forecasts/quote` | Котировка без сохранения (`from`, `to`, `date`) |
| POST | `/api/forecasts` | Сохранить прогноз (`from`, `to`, `date`, `userId`) |
| GET | `/api/forecasts` | История запросов (`userId`) |
| GET | `/api/forecasts/{id}` | Один прогноз |
| GET | `/api/subscriptions` | Подписки (`userId`) |
| POST | `/api/subscriptions` | Создать подписку |
| PATCH | `/api/subscriptions/{id}` | Включить / выключить (`active`) |
| DELETE | `/api/subscriptions/{id}` | Удалить подписку |

Пример котировки и входа:

```powershell
curl "http://localhost:8080/api/forecasts/quote?from=SVO&to=AER&date=2026-11-24"
curl -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" -d "{\"email\": \"demo@example.com\", \"password\": \"ChangeMe123\"}"
```

Прогноз `rec` — `buy` или `wait`. Подписка хранит целевую цену `target` и дату вылета. Котировку сначала запрашивает `POST /api/v1/forecast` у `diploma_ml`. Эвристика остаётся запасным путём: в тестах ML выключен (`app.ml.enabled=false`), при недоступном сервисе — тоже.
