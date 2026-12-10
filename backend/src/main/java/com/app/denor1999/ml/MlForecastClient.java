package com.app.denor1999.ml;

import com.app.denor1999.forecast.ForecastCalculator;
import com.app.denor1999.forecast.ForecastDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Component
public class MlForecastClient {

	private static final Logger log = LoggerFactory.getLogger(MlForecastClient.class);

	private final RestClient mlRestClient;
	private final MlProperties properties;

	public MlForecastClient(RestClient mlRestClient, MlProperties properties) {
		this.mlRestClient = mlRestClient;
		this.properties = properties;
	}

	public Optional<ForecastCalculator.Quote> tryQuote(String from, String to, LocalDate date) {
		if (!properties.isEnabled()) {
			return Optional.empty();
		}
		try {
			QuoteResponse response = mlRestClient.post()
					.uri("/api/v1/forecast")
					.contentType(MediaType.APPLICATION_JSON)
					.body(new QuoteRequest(from, to, date))
					.retrieve()
					.body(QuoteResponse.class);
			if (response == null) {
				return Optional.empty();
			}
			return Optional.of(response.toQuote());
		} catch (RestClientException exception) {
			log.warn("ML-сервис не ответил, прогноз посчитает эвристика: {}", exception.getMessage());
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
