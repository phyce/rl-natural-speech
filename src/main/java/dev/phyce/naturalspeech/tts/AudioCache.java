package dev.phyce.naturalspeech.tts;

import com.google.common.hash.Hashing;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

/**
 * Generated audio on disk, one file per key (named by the key's SHA-256) in a folder of its own per engine.
 * Past the size budget the oldest files are removed first.
 * Errors are logged and never thrown, a failed lookup is a miss: callers run on engine threads that must keep going.
 */
@Slf4j
public class AudioCache {
	private static final String EXTENSION = ".pcm";
	// clips are written here first and then moved into place, so a half written clip is never read back
	private static final String TEMP_EXTENSION = ".tmp";

	private final Filepath directory;
	private final IntSupplier sizeMegabytes;
	private final BooleanSupplier enabled;
	private final String name;
	// bytes in the folder, -1 until it is listed, so the folder is only listed again once it is over budget
	private long knownSize = -1;

	/**
	 * @param name engine name, for logs
	 */
	public AudioCache(Filepath directory, IntSupplier sizeMegabytes, BooleanSupplier enabled, String name) {
		this.directory = directory;
		this.sizeMegabytes = sizeMegabytes;
		this.enabled = enabled;
		this.name = name;
	}

	public boolean isEnabled() {
		return enabled.getAsBoolean();
	}

	@CheckForNull
	public synchronized byte[] get(String key) {
		Filepath file = fileFor(key);
		if (!file.isFile()) return null;

		try (InputStream inputStream = file.openInputStream()) {
			return inputStream.readAllBytes();
		} catch (IOException | RuntimeException e) {
			log.debug("Failed to read cached {} audio {}", name, file, e);
			return null;
		}
	}

	public synchronized void put(String key, byte[] audio) {
		Filepath file = fileFor(key);
		Filepath temp = directory.joinSegment(file.getFileName() + TEMP_EXTENSION);
		try {
			directory.createDirectories();
			temp.write(audio);
			temp.moveTo(file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			if (knownSize >= 0) knownSize += audio.length;
			if (knownSize < 0 || knownSize > budget()) trim();
		} catch (IOException | RuntimeException e) {
			log.warn("Failed to cache {} audio", name, e);
			try {
				temp.deleteIfExists();
			} catch (IOException | RuntimeException ignored) {
			}
		}
	}

	public synchronized void clear() {
		try {
			for (CachedFile cachedFile : listFiles()) {
				cachedFile.getFile().deleteIfExists();
			}
		} catch (IOException | RuntimeException e) {
			log.warn("Failed to clear the {} cache", name, e);
		}
		knownSize = -1;
	}

	private long budget() {
		return sizeMegabytes.getAsInt() * 1024L * 1024L;
	}

	private void trim() throws IOException {
		long budget = budget();

		List<CachedFile> cachedFiles = listFiles();
		long total = cachedFiles.stream().mapToLong(CachedFile::getSize).sum();
		if (total > budget) {
			// trim a little below the budget, so a full cache isn't listed again on every new clip
			long target = budget - budget / 10;
			cachedFiles.sort(Comparator.comparingLong(CachedFile::getLastModified));
			for (CachedFile cachedFile : cachedFiles) {
				if (total <= target) break;
				cachedFile.getFile().deleteIfExists();
				total -= cachedFile.getSize();
			}
		}
		knownSize = total;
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

	private Filepath fileFor(String key) {
		return directory.joinSegment(Hashing.sha256().hashString(key, StandardCharsets.UTF_8) + EXTENSION);
	}

	@Value
	private static class CachedFile {
		Filepath file;
		long size;
		long lastModified;
	}
}
