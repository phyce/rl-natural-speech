package dev.phyce.naturalspeech.tts;

import com.google.common.hash.Hashing;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import javax.annotation.CheckForNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

@Slf4j
@RequiredArgsConstructor
public class AudioFolder {
	private static final String EXTENSION = ".pcm";

	protected final Filepath directory;

	@CheckForNull
	public byte[] get(String key) {
		Filepath file = fileFor(key);
		if (!file.isFile()) return null;

		try (InputStream inputStream = file.openInputStream()) {
			return inputStream.readAllBytes();
		} catch (IOException e) {
			log.debug("Failed to read saved audio {}", file, e);
			return null;
		}
	}

	public void put(String key, byte[] audio) {
		try {
			directory.createDirectories();
			fileFor(key).write(audio);
		} catch (IOException e) {
			log.warn("Failed to save audio in {}", directory, e);
		}
	}

	private Filepath fileFor(String key) {
		return directory.joinSegment(Hashing.sha256().hashString(key, StandardCharsets.UTF_8) + EXTENSION);
	}
}
