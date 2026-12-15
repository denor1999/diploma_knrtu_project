package com.app.denor1999.ml;

import com.app.denor1999.forecast.ForecastCalculator;
import com.app.denor1999.forecast.ForecastDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Component
public class MlForecastClient {

	private static final Logger log = LoggerFactory.getLogger(MlForecastClient.class);

	private final MlProperties properties;
	private final JsonMapper jsonMapper;
	private final HttpClient httpClient;

	public MlForecastClient(MlProperties properties, JsonMapper jsonMapper) {
		this.properties = properties;
		this.jsonMapper = jsonMapper;
		this.httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()))
				.build();
	}

	public Optional<ForecastCalculator.Quote> tryQuote(String from,
	                                                   String to, LocalDate date) {
		if (!properties.isEnabled()) {
			return Optional.empty();
		}
		try {
			String payload = jsonMapper.writeValueAsString(
					new QuoteRequest(from, to, date));
			HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getBaseUrl() + "/api/v1/forecast"))
					.timeout(Duration.ofMillis(properties.getReadTimeoutMs()))
					.header("Content-Type", "application/json")
					.header("Accept", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(payload))
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				log.warn("ML-сервис не ответил: {} {}", response.statusCode(), response.body());
				return Optional.empty();
			}
			QuoteResponse quote = jsonMapper.readValue(response.body(), QuoteResponse.class);
			if (quote == null) {
				return Optional.empty();
			}
			return Optional.of(quote.toQuote());
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			log.warn("ML-сервис не ответил: {}", exception.getMessage());
			return Optional.empty();
		}
		catch (IOException exception) {
			log.warn("ML-сервис не ответил: {}", exception.getMessage());
			return Optional.empty();
		}
	}

	private record QuoteRequest(String from, String to, LocalDate date) {
	}

	private record QuoteResponse(
			String from,
			String to,
			LocalDate date,
			int current,
			int expected,
			int low,
			int high,
			int base,
			int deltaDay,
			List<ForecastDtos.Factor> factors,
			String rec,
			List<ForecastDtos.PricePoint> history,
			List<ForecastDtos.PricePoint> forecast,
			String updatedAt,
			LocalDate horizonDate) {

		private ForecastCalculator.Quote toQuote() {
			return new ForecastCalculator.Quote(
					from,
					to,
					date,
					current,
					expected,
					low,
					high,
					base,
					deltaDay,
					factors,
					rec,
					history,
					forecast,
					updatedAt,
					horizonDate);
		}
	}

}
