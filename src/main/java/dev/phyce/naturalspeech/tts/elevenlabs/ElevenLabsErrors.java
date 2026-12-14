package dev.phyce.naturalspeech.tts.elevenlabs;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.phyce.naturalspeech.errorlog.ErrorText;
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

	private ElevenLabsErrors() {}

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

		return ErrorText.oneLine(reason == null || reason.isBlank() ? body : reason, MAX_REASON_LENGTH);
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
}
