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
import java.util.Locale;
import javax.annotation.CheckForNull;

final class ElevenLabsErrors {
	private static final int MAX_REASON_LENGTH = 200;
	static final int MAX_BODY_LENGTH = 1000;
	private static final int HTTP_PAYMENT_REQUIRED = 402;
	private static final int HTTP_SERVER_ERROR = 500;
	private static final String ELEVENLABS_HAVING_PROBLEMS = "ElevenLabs is having problems right now. Try again later.";

	private ElevenLabsErrors() {}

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

	@CheckForNull
	static String reason(Gson gson, @CheckForNull String body) {
		if (body == null || body.isBlank()) return null;

		String reason = null;
		try {
			reason = fromJson(gson.fromJson(body, JsonElement.class));
		} catch (RuntimeException ignored) {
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
	private static String location(@CheckForNull JsonElement locationElement) {
		if (locationElement == null || !locationElement.isJsonArray()) return null;
		List<String> path = new ArrayList<>();
		for (JsonElement part : locationElement.getAsJsonArray()) {
			if (part.isJsonPrimitive()) path.add(part.getAsString());
		}
		return path.isEmpty() ? null : String.join(".", path);
	}

	@CheckForNull
	private static String string(JsonObject object, String key) {
		JsonElement element = object.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
	}

	static String httpFailure(Gson gson, String failed, int httpCode, @CheckForNull String body) {
		String reason = reason(gson, body);
		return failed + " (HTTP " + httpCode + ")" + (reason == null ? "" : ": " + reason);
	}

	static String reasonKey(Gson gson, int httpCode, @CheckForNull String body) {
		String code = errorCode(gson, body);
		return code == null ? String.valueOf(httpCode) : httpCode + " " + code;
	}

	@CheckForNull
	static String playerMessage(Gson gson, int httpCode, @CheckForNull String body) {
		String code = errorCode(gson, body);
		switch (code == null ? "" : code.toLowerCase(Locale.ROOT)) {
			case "invalid_api_key":
			case "missing_api_key":
				return "your ElevenLabs API key isn't valid. Check it in the Natural Speech settings.";
			case "missing_permissions":
			case "insufficient_permissions":
				return "your ElevenLabs API key isn't allowed to speak or list voices."
					+ " Turn those permissions on for the key at elevenlabs.io.";
			case "voice_not_found":
			case "voice_access_denied":
				return "a voice you picked isn't in your ElevenLabs library any more. Choose another.";
			case "model_access_denied":
			case "feature_not_available":
			case "subscription_required":
				return "your ElevenLabs plan doesn't include this voice model.";
			case "rate_limit_exceeded":
			case "concurrent_limit_exceeded":
			case "too_many_concurrent_requests":
				return "too many lines at once for your ElevenLabs plan, so some were skipped.";
			case "detected_unusual_activity":
				return "ElevenLabs blocked free-plan use from your connection. This often happens on a VPN.";
			case "system_busy":
			case "internal_error":
			case "service_unavailable":
			case "maintenance":
				return ELEVENLABS_HAVING_PROBLEMS;
			default:
				return httpCode >= HTTP_SERVER_ERROR ? ELEVENLABS_HAVING_PROBLEMS : null;
		}
	}

	@CheckForNull
	private static String errorCode(Gson gson, @CheckForNull String body) {
		try {
			JsonObject root = gson.fromJson(body, JsonObject.class);
			JsonElement detail = root == null ? null : root.has("detail") ? root.get("detail") : root.get("error");
			if (detail == null || !detail.isJsonObject()) return null;
			String code = string(detail.getAsJsonObject(), "code");
			return code != null ? code : string(detail.getAsJsonObject(), "status");
		} catch (RuntimeException ignored) {
			return null;
		}
	}

	static String describe(IOException e) {
		if (e instanceof UnknownHostException) return "could not resolve " + e.getMessage() + " (are you offline?)";
		if (e instanceof SocketTimeoutException) return "timed out";
		return e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
	}

	static String oneLine(String text, int maxLength) {
		text = text.replaceAll("\\s+", " ").trim();
		return text.length() <= maxLength ? text : text.substring(0, maxLength - 3) + "...";
	}
}
