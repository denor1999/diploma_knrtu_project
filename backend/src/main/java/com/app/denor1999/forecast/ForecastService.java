package com.app.denor1999.forecast;

import com.app.denor1999.auth.ApiException;
import com.app.denor1999.ml.MlForecastClient;
import com.app.denor1999.route.FlightRoute;
import com.app.denor1999.route.RouteRepository;
import com.app.denor1999.user.UserAccount;
import com.app.denor1999.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ForecastService {

	private static final ZoneId APP_ZONE = ZoneId.of("Europe/Moscow");
	private static final DateTimeFormatter HISTORY_LABEL = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru-RU"));
	private static final Map<String, String> AIRPORT_CITIES = Map.of(
			"SVO", "MOW",
			"DME", "MOW",
			"VKO", "MOW");
	private static final Map<String, Integer> DISTANCES = Map.of(
			"AER", 1360,
			"KZN", 720,
			"KGD", 1090,
			"LED", 635);

	private final MlForecastClient mlForecasts;
	private final ForecastRepository forecasts;
	private final RouteRepository routes;
	private final UserRepository users;
	private final JsonMapper jsonMapper;

	public ForecastService(
			MlForecastClient mlForecasts,
			ForecastRepository forecasts,
			RouteRepository routes,
			UserRepository users,
			JsonMapper jsonMapper) {
		this.mlForecasts = mlForecasts;
		this.forecasts = forecasts;
		this.routes = routes;
		this.users = users;
		this.jsonMapper = jsonMapper;
	}

	public ForecastDtos.ForecastResponse quote(String from, String to, LocalDate date) {
		String origin = requireAirport(from, "Откуда");
		String destination = requireAirport(to, "Куда");
		requireDifferentCities(origin, destination);
		LocalDate departure = requireFutureDate(date);
		ForecastCalculator.Quote quote = resolve(origin, destination, departure);
		Long routeId = routes.findByOriginCodeAndDestinationCode(origin, destination)
				.map(FlightRoute::getId)
				.orElse(null);
		return toQuoteResponse(routeId, quote);
	}

	@Transactional
	public ForecastDtos.ForecastResponse create(ForecastDtos.CreateRequest request) {
		String from = requireAirport(request.from(), "Откуда");
		String to = requireAirport(request.to(), "Куда");
		requireDifferentCities(from, to);
		LocalDate date = requireFutureDate(request.date());
		FlightRoute route = routes.findByOriginCodeAndDestinationCode(from, to)
				.orElseGet(() -> routes.save(new FlightRoute(from, to, DISTANCES.getOrDefault(to, 900), false)));
		UserAccount user = request.userId() == null ? null : users.findById(request.userId())
															 .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Пользователь не найден."));
		ForecastCalculator.Quote quote = resolve(from, to, date);
		Forecast saved = forecasts.save(new Forecast(
				route,
				user,
				date,
				quote.expected(),
				quote.current(),
				quote.low(),
				quote.high(),
				quote.rec(),
				writeJson(quote.factors())));
		return toQuoteResponse(saved.getId(), saved.getRoute().getId(), saved.getCreatedAt(), quote);
	}

	@Transactional(readOnly = true)
	public ForecastDtos.ForecastResponse one(Long id) {
		Forecast forecast = forecasts.findById(id)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Прогноз не найден."));
		LocalDate departure = requireFutureDate(forecast.getDepartureDate());
		ForecastCalculator.Quote quote = resolve(
				forecast.getRoute().getOriginCode(),
				forecast.getRoute().getDestinationCode(),
				departure);
		return toQuoteResponse(forecast.getId(), forecast.getRoute().getId(), forecast.getCreatedAt(), quote);
	}

	private void requireDifferentCities(String origin, String destination) {
		String originCity = AIRPORT_CITIES.getOrDefault(origin, origin);
		String destinationCity = AIRPORT_CITIES.getOrDefault(destination, destination);
		if (originCity.equals(destinationCity)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Выберите разные города вылета и прилёта.");
		}
	}

	private LocalDate requireFutureDate(LocalDate date) {
		LocalDate today = LocalDate.now(APP_ZONE);
		if (date == null) {
			return today.plusDays(1);
		}
		if (!date.isAfter(today)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Выберите дату больше текущей.");
		}
		return date;
	}

	private ForecastCalculator.Quote resolve(String from, String to, LocalDate date) {
		return mlForecasts.tryQuote(from, to, date).orElseThrow(() -> new ApiException(
				HttpStatus.SERVICE_UNAVAILABLE,
				"Ведутся технические работы. Прогноз временно недоступен."));
	}

	private ForecastDtos.ForecastResponse toQuoteResponse(Long routeId, ForecastCalculator.Quote quote) {
		return toQuoteResponse(null, routeId, null, quote);
	}

	private ForecastDtos.ForecastResponse toQuoteResponse(Long id, Long routeId, Instant createdAt, ForecastCalculator.Quote quote) {
		return new ForecastDtos.ForecastResponse(
				id,
				routeId,
				quote.from(),
				quote.to(),
				quote.date(),
				quote.current(),
				quote.expected(),
				quote.low(),
				quote.high(),
				quote.base(),
				quote.deltaDay(),
				quote.factors(),
				quote.rec(),
				quote.history(),
				quote.forecast(),
				quote.updatedAt(),
				quote.horizonDate(),
				createdAt);
	}

	@Transactional(readOnly = true)
	public List<ForecastDtos.HistoryItem> history(Long userId) {
		if (userId == null) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Укажите пользователя.");
		}
		return forecasts.findByUserIdOrderByCreatedAtDesc(userId).stream()
				.limit(8)
				.map(this::toHistory)
				.toList();
	}

	private ForecastDtos.HistoryItem toHistory(Forecast forecast) {
		return new ForecastDtos.HistoryItem(
				forecast.getId(),
				forecast.getRoute().getOriginCode(),
				forecast.getRoute().getDestinationCode(),
				forecast.getDepartureDate(),
				HISTORY_LABEL.format(forecast.getCreatedAt().atZone(APP_ZONE)),
				forecast.getCurrentPrice(),
				forecast.getRecommendation());
	}

	private String requireAirport(String value, String field) {
		if (value == null || value.isBlank()) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "Укажите аэропорт: " + field + ".");
		}
		return value.trim().toUpperCase(Locale.ROOT);
	}

	private String writeJson(List<ForecastDtos.Factor> factors) {
		return jsonMapper.writeValueAsString(factors);
	}

}
