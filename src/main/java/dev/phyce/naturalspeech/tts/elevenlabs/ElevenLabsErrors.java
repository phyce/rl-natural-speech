package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.CheckForNull;

/**
 * Pulls the human readable reason out of an ElevenLabs error response.
 *
 * <p>ElevenLabs usually answers with {@code {"detail": {"status": "...", "message": "..."}}}, but {@code detail} can
 * also be a plain string, or a list of validation errors ({@code [{"loc": [...], "msg": "..."}]}). Anything that
 * isn't JSON (proxy pages, empty bodies) falls back to the raw body, shortened.
 */
final class ElevenLabsErrors {
	private static final int MAX_REASON_LENGTH = 200;
	static final int MAX_BODY_LENGTH = 1000;
	private static final int HTTP_PAYMENT_REQUIRED = 402;

	private ElevenLabsErrors() {}

	/**
	 * Whether ElevenLabs refused the request because the account is out of credits. Seen as
	 * {@code {"detail": {"status": "quota_exceeded", ...}}} (sent with HTTP 401), and in the current error format as
	 * HTTP 402 with {@code {"detail": {"type": "payment_required", "code": "insufficient_credits", ...}}}.
	 * Other 401s (a bad API key) and 429s (rate limits, busy servers) are not credit problems.
	 */
	static boolean isOutOfCredits(Gson gson, int httpCode, @CheckForNull String body) {
		if (httpCode == HTTP_PAYMENT_REQUIRED) return true;
		if (body == null || body.isBlank()) return false;

		JsonElement root;
		try {
			root = gson.fromJson(body, JsonElement.class);
		} catch (RuntimeException e) {
			return false;
		}
		if (root == null || !root.isJsonObject()) return false;

		JsonObject object = root.getAsJsonObject();
		return isOutOfCreditsDetail(object.get("detail")) || isOutOfCreditsDetail(object.get("error"));
	}

	private static boolean isOutOfCreditsDetail(@CheckForNull JsonElement detail) {
		if (detail == null || !detail.isJsonObject()) return false;
		JsonObject object = detail.getAsJsonObject();

		return isOutOfCreditsCode(string(object, "status"))
			|| isOutOfCreditsCode(string(object, "code"))
			|| "payment_required".equalsIgnoreCase(string(object, "type"));
	}

	private static boolean isOutOfCreditsCode(@CheckForNull String code) {
		return "quota_exceeded".equalsIgnoreCase(code) || "insufficient_credits".equalsIgnoreCase(code);
	}

	/**
	 * @return the error reason, or null if the body is empty.
	 */
	@CheckForNull
	static String reason(Gson gson, @CheckForNull String body) {
		if (body == null || body.isBlank()) return null;

		String reason = null;
		try {
			reason = fromJson(gson.fromJson(body, JsonElement.class));
		} catch (RuntimeException ignored) {
			// not JSON, use the raw body
		}

		return oneLine(reason == null || reason.isBlank() ? body : reason, MAX_REASON_LENGTH);
	}

	@CheckForNull
	private static String fromJson(@CheckForNull JsonElement root) {
		if (root == null || !root.isJsonObject()) return null;
		JsonObject object = root.getAsJsonObject();

		String reason = fromDetail(object.get("detail"));
		if (reason == null) reason = fromDetail(object.get("error"));
		if (reason == null) reason = string(object, "message");
		return reason;
	}

	@CheckForNull
	private static String fromDetail(@CheckForNull JsonElement detail) {
		if (detail == null || detail.isJsonNull()) return null;
		if (detail.isJsonPrimitive()) return detail.getAsString();
		if (detail.isJsonArray()) return fromValidationErrors(detail.getAsJsonArray());
		if (!detail.isJsonObject()) return null;

		JsonObject object = detail.getAsJsonObject();
		String message = string(object, "message");
		if (message == null) message = string(object, "msg");
		String status = string(object, "status");
		if (status == null) status = string(object, "code");

		if (message == null) return status;
		return status == null ? message : message + " [" + status + "]";
	}

	@CheckForNull
	private static String fromValidationErrors(JsonArray errors) {
		List<String> parts = new ArrayList<>();
		for (JsonElement error : errors) {
			if (error.isJsonPrimitive()) {
				parts.add(error.getAsString());
			}
			else if (error.isJsonObject()) {
				JsonObject object = error.getAsJsonObject();
				String message = string(object, "msg");
				if (message == null) message = string(object, "message");
				if (message == null) continue;

				String location = location(object.get("loc"));
				parts.add(location == null ? message : location + ": " + message);
			}
		}
		return parts.isEmpty() ? null : String.join("; ", parts);
	}

	@CheckForNull
	private static String location(@CheckForNull JsonElement loc) {
		if (loc == null || !loc.isJsonArray()) return null;
		List<String> path = new ArrayList<>();
		for (JsonElement part : loc.getAsJsonArray()) {
			if (part.isJsonPrimitive()) path.add(part.getAsString());
		}
		return path.isEmpty() ? null : String.join(".", path);
	}

	@CheckForNull
	private static String string(JsonObject object, String key) {
		JsonElement element = object.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
	}

	/** E.g. "ElevenLabs couldn't speak a line (HTTP 400): reason", without the reason if the body is empty. */
	static String httpFailure(Gson gson, String failed, int httpCode, @CheckForNull String body) {
		String reason = reason(gson, body);
		return failed + " (HTTP " + httpCode + ")" + (reason == null ? "" : ": " + reason);
	}

	/**
	 * Identifies why a request failed, so its chat line is shown once: the HTTP status plus {@code detail.code} or
	 * {@code detail.status}, e.g. "401 invalid_api_key". Not the message, it can hold per-request values.
	 */
	static String reasonKey(Gson gson, int httpCode, @CheckForNull String body) {
		String code = null;
		try {
			JsonObject root = gson.fromJson(body, JsonObject.class);
			JsonElement detail = root == null ? null : root.has("detail") ? root.get("detail") : root.get("error");
			if (detail != null && detail.isJsonObject()) {
				code = string(detail.getAsJsonObject(), "code");
				if (code == null) code = string(detail.getAsJsonObject(), "status");
			}
		} catch (RuntimeException ignored) {
			// not a JSON object, the status alone
		}
		return code == null ? String.valueOf(httpCode) : httpCode + " " + code;
	}

	/** A short reason for a failed connection, e.g. "could not resolve api.elevenlabs.io (are you offline?)". */
	static String describe(IOException e) {
		if (e instanceof UnknownHostException) return "could not resolve " + e.getMessage() + " (are you offline?)";
		if (e instanceof SocketTimeoutException) return "timed out";
		return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
	}

	/** Squashes whitespace and line breaks into single spaces and caps the length. */
	static String oneLine(String text, int maxLength) {
		text = text.replaceAll("\\s+", " ").trim();
		return text.length() <= maxLength ? text : text.substring(0, maxLength - 3) + "...";
	}
}
