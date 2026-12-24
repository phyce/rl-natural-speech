package dev.phyce.naturalspeech.books;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.regex.Pattern;
import javax.annotation.CheckForNull;
import lombok.Value;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.util.Filepath;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

@Slf4j
@Singleton
public class BookCatalog {
	private static final HttpUrl CATALOG_URL =
		HttpUrl.get("https://raw.githubusercontent.com/phyce/rl-natural-speech-books/main/books.json");
	private static final String CATALOG_FILE = "book_catalog.json";
	private static final Duration REFRESH_AFTER = Duration.ofDays(1);
	private static final Pattern SENTENCE_END = Pattern.compile("[.!?\\n]+");
	private static final int MINIMUM_PROBE_CHARACTERS = 24;
	private static final int MAXIMUM_PROBES = 5;
	private static final int PAGE_START_CHARACTERS = 40;

	private final OkHttpClient httpClient;
	private final Gson gson;
	private final ScheduledExecutorService executor;
	private volatile List<CatalogBook> books = List.of();
	private volatile Map<Integer, CatalogBook> booksByItem = Map.of();

	@Inject
	public BookCatalog(OkHttpClient httpClient, Gson gson, ScheduledExecutorService executor) {
		this.httpClient = httpClient;
		this.gson = gson;
		this.executor = executor;
	}

	public void load(Filepath directory) {
		Filepath file = directory.joinSegment(CATALOG_FILE);
		executor.execute(() -> {
			if (file.exists()) {
				try (Reader reader = file.openReader()) {
					read(reader);
				} catch (IOException | JsonParseException e) {
					log.error("Failed to read the book catalog from {}", file, e);
				}
			}
			if (isOutdated(file)) download(file);
		});
	}

	@CheckForNull
	public CatalogMatch find(String shownText) {
		List<String> probes = new ArrayList<>();
		for (String sentence : SENTENCE_END.split(shownText)) {
			String normalized = normalize(sentence);
			if (normalized.length() >= MINIMUM_PROBE_CHARACTERS) probes.add(normalized);
		}
		if (probes.isEmpty()) return null;

		probes.sort(Comparator.comparingInt(String::length).reversed());
		probes = probes.subList(0, Math.min(MAXIMUM_PROBES, probes.size()));

		CatalogBook best = null;
		int bestCount = 0;
		for (CatalogBook book : books) {
			int count = 0;
			for (String probe : probes) {
				if (book.getNormalizedText().contains(probe)) count++;
			}
			if (count > bestCount) {
				best = book;
				bestCount = count;
			}
		}
		if (best == null || bestCount * 2 < probes.size()) return null;

		return new CatalogMatch(best.getTitle(), best.numberedPages(), best.pageContaining(probes));
	}

	@CheckForNull
	public CatalogMatch findByItem(int itemId) {
		CatalogBook book = booksByItem.get(itemId);
		return book == null ? null : new CatalogMatch(book.getTitle(), book.numberedPages(), 1);
	}

	@CheckForNull
	public CatalogPosition positionOf(String title, String shownText) {
		CatalogBook book = null;
		for (CatalogBook candidate : books) {
			if (candidate.getTitle().equals(title)) {
				book = candidate;
				break;
			}
		}
		if (book == null) return null;

		List<String> probes = new ArrayList<>();
		String shownStart = normalize(shownText);
		probes.add(shownStart.substring(0, Math.min(PAGE_START_CHARACTERS, shownStart.length())));
		for (String sentence : SENTENCE_END.split(shownText)) probes.add(normalize(sentence));

		for (String probe : probes) {
			if (probe.length() < MINIMUM_PROBE_CHARACTERS) continue;

			for (int index = 0; index < book.getPages().size(); index++) {
				int offset = normalize(book.getPages().get(index)).indexOf(probe);
				if (offset >= 0) return new CatalogPosition(index + 1, offset);
			}
		}
		return null;
	}

	private boolean isOutdated(Filepath file) {
		if (!file.exists()) return true;

		try {
			Instant modified = file.getLastModifiedTime().toInstant();
			return modified.plus(REFRESH_AFTER).isBefore(Instant.now());
		} catch (IOException e) {
			return true;
		}
	}

	private void download(Filepath file) {
		Request request = new Request.Builder().url(CATALOG_URL).build();
		httpClient.newCall(request).enqueue(new Callback() {
			@Override
			public void onFailure(Call call, IOException e) {
				log.debug("Failed to download the book catalog", e);
			}

			@Override
			public void onResponse(Call call, Response response) {
				try (ResponseBody body = response.body()) {
					if (!response.isSuccessful() || body == null) {
						log.debug("Book catalog download answered {}", response.code());
						return;
					}

					String json = body.string();
					if (read(new StringReader(json))) file.write(json);
				} catch (IOException | JsonParseException e) {
					log.debug("Failed to update the book catalog", e);
				}
			}
		});
	}

	private boolean read(Reader reader) {
		StoredCatalog stored = gson.fromJson(reader, StoredCatalog.class);
		if (stored == null || stored.books == null) return false;

		List<CatalogBook> loaded = new ArrayList<>();
		Map<Integer, CatalogBook> loadedByItem = new HashMap<>();
		for (StoredBook book : stored.books) {
			if (book == null || book.title == null || book.pages == null || book.pages.isEmpty()) continue;

			CatalogBook catalogBook = new CatalogBook(book.title, List.copyOf(book.pages), normalize(String.join(" ", book.pages)));
			loaded.add(catalogBook);
			if (book.items == null) continue;

			for (Integer item : book.items) {
				if (item != null) loadedByItem.putIfAbsent(item, catalogBook);
			}
		}
		if (loaded.isEmpty()) return false;

		books = List.copyOf(loaded);
		booksByItem = Map.copyOf(loadedByItem);
		log.debug("Book catalog has {} books", loaded.size());
		return true;
	}

	static String normalize(String text) {
		StringBuilder normalized = new StringBuilder(text.length());
		for (int index = 0; index < text.length(); index++) {
			char character = text.charAt(index);
			if (Character.isLetterOrDigit(character)) normalized.append(Character.toLowerCase(character));
		}
		return normalized.toString();
	}

	@Value
	public static class CatalogPosition {
		int page;
		int offset;
	}

	@Value
	public static class CatalogMatch {
		String title;
		TreeMap<Integer, String> pages;
		int firstPage;
	}

	@Value
	private static class CatalogBook {
		String title;
		List<String> pages;
		String normalizedText;

		TreeMap<Integer, String> numberedPages() {
			TreeMap<Integer, String> numbered = new TreeMap<>();
			for (int index = 0; index < pages.size(); index++) numbered.put(index + 1, pages.get(index));
			return numbered;
		}

		int pageContaining(List<String> probes) {
			for (String probe : probes) {
				for (int index = 0; index < pages.size(); index++) {
					if (normalize(pages.get(index)).contains(probe)) return index + 1;
				}
			}
			return 1;
		}
	}

	private static class StoredCatalog {
		List<StoredBook> books;
	}

	private static class StoredBook {
		String title;
		List<String> pages;
		List<Integer> items;
	}
}
