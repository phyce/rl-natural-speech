package dev.phyce.naturalspeech.books;

import com.google.common.hash.Hashing;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.tts.AudioFolder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ScheduledExecutorService;
import javax.annotation.CheckForNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

@Slf4j
@Singleton
public class LibraryAudio {
	private static final String AUDIO_DIRECTORY = "audio";

	private final ScheduledExecutorService executor;
	@CheckForNull
	private volatile Filepath directory;

	@Inject
	public LibraryAudio(ScheduledExecutorService executor) {
		this.executor = executor;
	}

	public void load(Filepath libraryDirectory) {
		directory = libraryDirectory.joinSegment(AUDIO_DIRECTORY);
	}

	@CheckForNull
	public AudioFolder folderFor(String title) {
		Filepath bookDirectory = directoryFor(title);
		return bookDirectory == null ? null : new AudioFolder(bookDirectory);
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
		});
	}
}
