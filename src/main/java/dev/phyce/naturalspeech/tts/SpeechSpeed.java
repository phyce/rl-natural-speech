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

/**
 * Turns the "Speech speed" setting (a percentage, 100 = normal) into what each engine understands.
 * At 100% every engine is left exactly as it was before the setting existed.
 */
@Slf4j
public final class SpeechSpeed {
	// Same bounds as the @Range on NaturalSpeechConfig.speechSpeed()
	public static final int MIN_PERCENT = 50;
	public static final int DEFAULT_PERCENT = 100;
	public static final int MAX_PERCENT = 200;

	// ElevenLabs voice_settings.speed accepts 0.7 to 1.2, 1.0 is normal speed.
	private static final float ELEVENLABS_MIN_SPEED = 0.7f;
	private static final float ELEVENLABS_MAX_SPEED = 1.2f;

	private SpeechSpeed() {}

	public static int clampPercent(int percent) {
		return Math.max(MIN_PERCENT, Math.min(MAX_PERCENT, percent));
	}

	public static boolean isDefault(int percent) {
		return clampPercent(percent) == DEFAULT_PERCENT;
	}

	/**
	 * Value for Piper's --length_scale launch argument, or null to keep the voice pack's own pace.
	 * Piper replaces the voice pack's length_scale with this value instead of multiplying it,
	 * so it is scaled from the pack's own value (vctk, for example, ships 1.4).
	 */
	@CheckForNull
	public static Float piperLengthScale(Gson gson, File onnxMetadata, int percent) {
		if (isDefault(percent)) return null;
		return readModelLengthScale(gson, onnxMetadata) * DEFAULT_PERCENT / clampPercent(percent);
	}

	/**
	 * Value for ElevenLabs' voice_settings.speed, or null to send no voice settings at all.
	 */
	@CheckForNull
	public static Float elevenLabsSpeed(int percent) {
		if (isDefault(percent)) return null;
		float speed = clampPercent(percent) / (float) DEFAULT_PERCENT;
		return Math.max(ELEVENLABS_MIN_SPEED, Math.min(ELEVENLABS_MAX_SPEED, speed));
	}

	// Reads inference.length_scale from the voice pack's .onnx.json, Piper's own default is 1.0.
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
