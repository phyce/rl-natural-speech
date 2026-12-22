package dev.phyce.naturalspeech.tts;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import javax.annotation.CheckForNull;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class SpeechSpeed {
	public static final int MIN_PERCENT = 25;
	public static final int DEFAULT_PERCENT = 100;
	public static final int MAX_PERCENT = 200;

	private static final float ELEVENLABS_MIN_SPEED = 0.7f;
	private static final float ELEVENLABS_MAX_SPEED = 1.2f;

	private static final float MIN_PIPER_LENGTH_MULTIPLIER = 0.25f;
	private static final float DEFAULT_PIPER_FIXED_DURATION_RATIO = 0.34f;

	private SpeechSpeed() {}

	public static int clampPercent(int percent) {
		return Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, percent));
	}

	public static boolean isDefault(int percent) {
		return clampPercent(percent) == DEFAULT_PERCENT;
	}

	@CheckForNull
	public static Float piperLengthScale(Gson gson, @CheckForNull Float fixedDurationRatio, File onnxMetadata,
		int percent) {
		if (isDefault(percent)) return null;
		float speed = clampPercent(percent) / (float) DEFAULT_PERCENT;
		float ratio = fixedDurationRatio == null || fixedDurationRatio < 0
			? DEFAULT_PIPER_FIXED_DURATION_RATIO
			: fixedDurationRatio;
		return readModelLengthScale(gson, onnxMetadata) * piperLengthMultiplier(speed, ratio);
	}

	private static float piperLengthMultiplier(float speed, float fixedDurationRatio) {
		return Math.max(MIN_PIPER_LENGTH_MULTIPLIER, (1 + fixedDurationRatio) / speed - fixedDurationRatio);
	}

	@CheckForNull
	public static Float elevenLabsSpeed(int percent) {
		if (isDefault(percent)) return null;
		float speed = clampPercent(percent) / (float) DEFAULT_PERCENT;
		return Math.max(ELEVENLABS_MIN_SPEED, Math.min(ELEVENLABS_MAX_SPEED, speed));
	}

	private static float readModelLengthScale(Gson gson, File onnxMetadata) {
		try (Reader reader = Files.newBufferedReader(onnxMetadata.toPath(), StandardCharsets.UTF_8)) {
			JsonObject root = gson.fromJson(reader, JsonObject.class);
			JsonElement inference = root == null ? null : root.get("inference");
			if (inference != null && inference.isJsonObject()) {
				JsonElement lengthScale = inference.getAsJsonObject().get("length_scale");
				if (lengthScale != null && lengthScale.isJsonPrimitive()) {
					float value = lengthScale.getAsFloat();
					if (value > 0 && !Float.isInfinite(value)) return value;
				}
			}
		} catch (IOException | RuntimeException e) {
			log.warn("Could not read length_scale from {}, assuming 1.0", onnxMetadata, e);
		}
		return 1.0f;
	}
}
