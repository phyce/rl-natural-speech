package dev.phyce.naturalspeech.books;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledExecutorService;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;

@Slf4j
@Singleton
public class BookLibrary {
	private static final String LIBRARY_FILE = "library.json";
	private static final String UNFINISHED_FILE = "library-unfinished.json";

	private final Gson gson;
	private final ScheduledExecutorService executor;
	private final NaturalSpeechConfig config;
	private final Map<String, TreeMap<Integer, String>> books = new LinkedHashMap<>();
	private final Map<String, ReadableKind> kinds = new HashMap<>();
	private final Map<String, TreeMap<Integer, String>> unsavedBooks = new HashMap<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
	@CheckForNull
	private Filepath file;

	@Inject
	public BookLibrary(Gson gson, ScheduledExecutorService executor, NaturalSpeechConfig config) {
		this.gson = gson;
		this.executor = executor;
		this.config = config;
	}

	public void load(Filepath directory) {
		synchronized (this) {
			file = directory.joinSegment(LIBRARY_FILE);
			books.clear();
			kinds.clear();
			unsavedBooks.clear();
			if (file.exists()) {
				try (Reader reader = file.openReader()) {
					StoredLibrary stored = gson.fromJson(reader, StoredLibrary.class);
					if (stored != null && stored.books != null) {
						for (StoredBook book : stored.books) {
							if (book.title == null || book.pages == null) continue;

							books.put(book.title, new TreeMap<>(book.pages));
							if (book.kind != null) kinds.put(book.title, book.kind);
						}
					}
				} catch (IOException | JsonParseException e) {
					log.error("Failed to read the book library from {}", file, e);
					setUnreadableFileAside();
				}
			}
		}
		notifyListeners();
	}

	public synchronized boolean keepsBook(String title) {
		return books.containsKey(title) || config.saveBooksToLibrary();
	}

	public void addPages(String title, @CheckForNull ReadableKind kind, Map<Integer, String> pages) {
		synchronized (this) {
			if (!keepsBook(title)) {
				putPages(unsavedBooks.computeIfAbsent(title, newTitle -> new TreeMap<>()), pages);
				return;
			}

			TreeMap<Integer, String> book = books.remove(title);
			boolean changed = book == null;
			if (book == null) book = unsavedBooks.remove(title);
			if (book == null) book = new TreeMap<>();
			if (putPages(book, pages)) changed = true;
			books.put(title, book);
			if (kind != null && kind != kinds.put(title, kind)) changed = true;
			if (!changed) return;

			save();
		}
		notifyListeners();
	}

	public void setPages(String title, ReadableKind kind, Map<Integer, String> pages) {
		synchronized (this) {
			if (!keepsBook(title)) {
				unsavedBooks.put(title, new TreeMap<>(pages));
				return;
			}

			unsavedBooks.remove(title);
			TreeMap<Integer, String> previous = books.remove(title);
			TreeMap<Integer, String> book = new TreeMap<>(pages);
			books.put(title, book);
			ReadableKind previousKind = kinds.put(title, kind);
			if (book.equals(previous) && kind == previousKind) return;

			save();
		}
		notifyListeners();
	}

	private static boolean putPages(TreeMap<Integer, String> book, Map<Integer, String> pages) {
		boolean changed = false;
		for (Map.Entry<Integer, String> page : pages.entrySet()) {
			String text = page.getValue();
			String previousText = book.put(page.getKey(), text);
			if (text.equals(previousText)) continue;

			changed = true;
			boolean stillLoading = previousText == null || previousText.startsWith(text) || text.startsWith(previousText);
			if (!stillLoading) book.tailMap(page.getKey(), false).clear();
		}
		return changed;
	}

	public List<String> replaceOutdatedBooks(BookCatalog catalog) {
		List<String> removedTitles = new ArrayList<>();
		synchronized (this) {
			Map<String, TreeMap<Integer, String>> savedBooks = new LinkedHashMap<>(books);
			boolean changed = false;
			books.clear();
			for (Map.Entry<String, TreeMap<Integer, String>> savedBook : savedBooks.entrySet()) {
				String savedTitle = savedBook.getKey();
				List<BookCatalog.CatalogMatch> replacements = catalog.findReplacements(savedTitle, savedBook.getValue().values());
				if (replacements.isEmpty()) {
					books.put(savedTitle, savedBook.getValue());
					continue;
				}

				changed = true;
				for (BookCatalog.CatalogMatch replacement : replacements) {
					String title = replacement.getTitle();
					boolean savedSeparately = !title.equals(savedTitle) && savedBooks.containsKey(title);
					if (savedSeparately || books.containsKey(title)) continue;

					books.put(title, replacement.getPages());
					kinds.put(title, replacement.getKind());
				}
			}
			if (!changed) return removedTitles;

			for (String savedTitle : savedBooks.keySet()) {
				if (books.containsKey(savedTitle)) continue;

				kinds.remove(savedTitle);
				removedTitles.add(savedTitle);
			}
			save();
		}
		notifyListeners();
		return removedTitles;
	}

	public void findMissingKinds(BookCatalog catalog) {
		synchronized (this) {
			boolean changed = false;
			for (Map.Entry<String, TreeMap<Integer, String>> book : books.entrySet()) {
				if (kinds.containsKey(book.getKey())) continue;

				BookCatalog.CatalogMatch match = catalog.find(String.join("\n", book.getValue().values()), List.of(book.getKey()));
				if (match == null) continue;

				kinds.put(book.getKey(), match.getKind());
				changed = true;
			}
			if (!changed) return;

			save();
		}
		notifyListeners();
	}

	public void deleteBook(String title) {
		synchronized (this) {
			if (books.remove(title) == null) return;
			kinds.remove(title);

			save();
		}
		notifyListeners();
	}

	public synchronized TreeMap<Integer, String> getPages(String title) {
		TreeMap<Integer, String> book = books.containsKey(title) ? books.get(title) : unsavedBooks.get(title);
		return book == null ? new TreeMap<>() : new TreeMap<>(book);
	}

	public synchronized List<LibraryBook> listBooks() {
		List<LibraryBook> list = new ArrayList<>();
		books.forEach((title, pages) -> list.add(new LibraryBook(title, kinds.getOrDefault(title, ReadableKind.OTHER), pages.size())));
		Collections.reverse(list);
		return list;
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	private void setUnreadableFileAside() {
		Filepath backup = file.getParent().joinSegment("library-unreadable-" + System.currentTimeMillis() + ".json");
		try {
			file.moveTo(backup);
			log.info("Kept the unreadable book library as {}", backup);
		} catch (IOException e) {
			log.error("Failed to set the unreadable book library aside, books won't be saved until the next start", e);
			file = null;
		}
	}

	private static void write(Filepath target, String json) throws IOException {
		Filepath unfinished = target.getParent().joinSegment(UNFINISHED_FILE);
		unfinished.write(json);
		unfinished.moveTo(target, StandardCopyOption.ATOMIC_MOVE);
	}

	private void notifyListeners() {
		listeners.forEach(Runnable::run);
	}

	private void save() {
		Filepath target = file;
		if (target == null) return;

		StoredLibrary stored = new StoredLibrary();
		stored.books = new ArrayList<>();
		books.forEach((title, pages) -> {
			StoredBook book = new StoredBook();
			book.title = title;
			book.kind = kinds.get(title);
			book.pages = new TreeMap<>(pages);
			stored.books.add(book);
		});
		String json = gson.toJson(stored);
		executor.execute(() -> {
			try {
				write(target, json);
			} catch (IOException e) {
				log.error("Failed to save the book library to {}", target, e);
			}
		});
	}

	@Value
	public static class LibraryBook {
		String title;
		ReadableKind kind;
		int pageCount;
	}

	private static class StoredLibrary {
		List<StoredBook> books;
	}

	private static class StoredBook {
		String title;
		ReadableKind kind;
		Map<Integer, String> pages;
	}
}
