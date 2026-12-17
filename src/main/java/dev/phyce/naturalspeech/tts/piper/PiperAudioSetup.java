package dev.phyce.naturalspeech.tts.piper;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;

/**
 * Everything about a Piper process that decides the audio it makes, apart from the input line:
 * its launch arguments (model, speed, ...) and the files they point to.
 * Also tells whether a clip read from the process holds all the speech Piper reported for it.
 */
@Slf4j
final class PiperAudioSetup {
	// Piper's own default when a voice pack doesn't name its sample rate
	private static final int DEFAULT_SAMPLE_RATE = 22050;
	// Piper loads the voice pack's config from the model path plus this, when no --config is given
	private static final String MODEL_CONFIG_EXTENSION = ".json";
	// [2024-03-08 16:07:17.781] [piper] [info] Real-time factor: 0.45 (infer=0.66 sec, audio=1.45 sec)
	private static final Pattern REPORTED_AUDIO_SECONDS = Pattern.compile("audio=(\\S+) sec\\)$");

	private final String identity;
	private final int sampleRate;

	/**
	 * @param command the exact command the process was started with
	 */
	PiperAudioSetup(List<String> command, Path modelPath) {
		File modelConfig = new File(modelPath + MODEL_CONFIG_EXTENSION);

		StringBuilder builder = new StringBuilder("piper");
		for (String argument : command) {
			builder.append('\n').append(argument);
			// a file passed to Piper (the executable, the model) counts with its size and date,
			// so replacing it with a different file of the same name doesn't replay the old audio
			appendFingerprint(builder, new File(argument));
		}
		builder.append('\n').append(modelConfig);
		appendFingerprint(builder, modelConfig);

		identity = builder.toString();
		sampleRate = readSampleRate(modelConfig);
	}

	/**
	 * @param inputLine the exact line written to Piper's stdin
	 */
	String cacheKey(String inputLine) {
		return identity + "\n" + inputLine;
	}

	/**
	 * @param reportedSeconds the audio length Piper logged for the clip, -1 if it logged none
	 * @return true if the clip holds at least all the speech Piper reported (Piper adds silence after sentences)
	 */
	boolean isComplete(int clipBytes, double reportedSeconds) {
		// 16-bit samples, so an odd length is a clip cut mid-sample
		if (reportedSeconds < 0 || clipBytes % 2 != 0) return false;
		// one sample of slack for rounding
		long minBytes = (Math.round(reportedSeconds * sampleRate) - 1) * 2;
		return clipBytes >= minBytes;
	}

	/**
	 * @return the audio seconds in Piper's "Real-time factor" log line, -1 if the line has none
	 */
	static double parseReportedAudioSeconds(String stderrLine) {
		Matcher match = REPORTED_AUDIO_SECONDS.matcher(stderrLine);
		if (!match.find()) return -1;
		try {
			return Double.parseDouble(match.group(1));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	private static void appendFingerprint(StringBuilder builder, File file) {
		if (file.isFile()) {
			builder.append(" (").append(file.length()).append(" bytes, ").append(file.lastModified()).append(')');
		}
	}

	private static int readSampleRate(File modelConfig) {
		try (Reader reader = Files.newBufferedReader(modelConfig.toPath(), StandardCharsets.UTF_8)) {
			JsonElement root = new JsonParser().parse(reader);
			JsonElement audio = root.isJsonObject() ? root.getAsJsonObject().get("audio") : null;
			JsonElement sampleRate = audio != null && audio.isJsonObject()
				? audio.getAsJsonObject().get("sample_rate")
				: null;
			if (sampleRate != null && sampleRate.isJsonPrimitive() && sampleRate.getAsInt() > 0) {
				return sampleRate.getAsInt();
			}
		} catch (IOException | RuntimeException e) {
			log.debug("Could not read the sample rate from {}, assuming {}", modelConfig, DEFAULT_SAMPLE_RATE, e);
		}
		return DEFAULT_SAMPLE_RATE;
	}
}
