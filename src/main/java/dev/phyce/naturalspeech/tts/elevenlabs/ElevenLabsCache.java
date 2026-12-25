package dev.phyce.naturalspeech.tts.elevenlabs;

import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.tts.AudioFolder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

@Slf4j
public class ElevenLabsCache extends AudioFolder {
	private final NaturalSpeechConfig config;

	public ElevenLabsCache(Filepath directory, NaturalSpeechConfig config) {
		super(directory);
		this.config = config;
	}

	@Override
	public void put(String key, byte[] audio) {
		super.put(key, audio);
		try {
			trim();
		} catch (IOException e) {
			log.warn("Failed to trim the ElevenLabs cache", e);
		}
	}

	public void clear() {
		try {
			for (CachedFile cachedFile : listFiles()) {
				cachedFile.getFile().deleteIfExists();
			}
		} catch (IOException e) {
			log.warn("Failed to clear the ElevenLabs cache", e);
		}
	}

	private void trim() throws IOException {
		long budget = config.elevenLabsCacheSize() * 1024L * 1024L;

		List<CachedFile> cachedFiles = listFiles();
		long total = cachedFiles.stream().mapToLong(CachedFile::getSize).sum();
		if (total <= budget) return;

		cachedFiles.sort(Comparator.comparingLong(CachedFile::getLastModified));
		for (CachedFile cachedFile : cachedFiles) {
			if (total <= budget) break;
			cachedFile.getFile().deleteIfExists();
			total -= cachedFile.getSize();
		}
	}

	private List<CachedFile> listFiles() throws IOException {
		if (!directory.isDirectory()) return new ArrayList<>();

		List<CachedFile> cachedFiles = new ArrayList<>();
		try (Stream<Filepath> files = directory.walk(1)) {
			for (Filepath file : files.filter(Filepath::isFile).collect(Collectors.toList())) {
				cachedFiles.add(new CachedFile(file, file.size(), file.getLastModifiedTime().toMillis()));
			}
		}
		return cachedFiles;
	}

	@Value
	private static class CachedFile {
		Filepath file;
		long size;
		long lastModified;
	}
}
