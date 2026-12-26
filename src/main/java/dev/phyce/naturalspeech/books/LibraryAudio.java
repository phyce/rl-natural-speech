package dev.phyce.naturalspeech.books;

import com.google.common.hash.Hashing;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.tts.AudioFolder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.CheckForNull;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

@Slf4j
@Singleton
public class LibraryAudio {
	private static final String AUDIO_DIRECTORY = "audio";
	private static final int MEASURE_DELAY_SECONDS = 1;

	private final ScheduledExecutorService executor;
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
	private final AtomicBoolean measurementScheduled = new AtomicBoolean();
	@CheckForNull
	private volatile Filepath directory;
	@Getter
	private volatile long savedBytes;

	@Inject
	public LibraryAudio(ScheduledExecutorService executor) {
		this.executor = executor;
	}

	public void load(Filepath libraryDirectory) {
		directory = libraryDirectory.joinSegment(AUDIO_DIRECTORY);
		executor.execute(this::measure);
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	@CheckForNull
	public AudioFolder folderFor(String title) {
		Filepath bookDirectory = directoryFor(title);
		if (bookDirectory == null) return null;

		return new AudioFolder(bookDirectory) {
			@Override
			public void put(String key, byte[] audio) {
				super.put(key, audio);
				measureSoon();
			}
		};
	}

	public void deleteBook(String title) {
		delete(directoryFor(title));
	}

	public void clear() {
		delete(directory);
	}

	@CheckForNull
	private Filepath directoryFor(String title) {
		Filepath audioDirectory = directory;
		if (audioDirectory == null) return null;

		return audioDirectory.joinSegment(Hashing.murmur3_128().hashString(title, StandardCharsets.UTF_8).toString());
	}

	private void delete(@CheckForNull Filepath target) {
		if (target == null) return;

		executor.execute(() -> {
			if (!target.isDirectory()) return;
			try {
				target.deleteRecursively();
			} catch (IOException e) {
				log.warn("Failed to delete book audio in {}", target, e);
			}
			measure();
		});
	}

	private void measureSoon() {
		if (!measurementScheduled.compareAndSet(false, true)) return;

		executor.schedule(() -> {
			measurementScheduled.set(false);
			measure();
		}, MEASURE_DELAY_SECONDS, TimeUnit.SECONDS);
	}

	private void measure() {
		Filepath audioDirectory = directory;
		if (audioDirectory == null) return;

		long total = 0;
		if (audioDirectory.isDirectory()) {
			try (Stream<Filepath> files = audioDirectory.walk()) {
				for (Filepath file : files.filter(Filepath::isFile).collect(Collectors.toList())) {
					total += file.size();
				}
			} catch (IOException | UncheckedIOException e) {
				log.debug("Failed to measure the saved book audio", e);
				return;
			}
		}
		savedBytes = total;
		listeners.forEach(Runnable::run);
	}
}
