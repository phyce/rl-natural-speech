package dev.phyce.naturalspeech.errorlog;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.CheckForNull;
import lombok.extern.slf4j.Slf4j;

/**
 * In-memory log of the errors and warnings the plugin ran into this session, shown in the "Error log" panel tab.
 *
 * <p>Entries come from two places:
 * <ul>
 *     <li>Structured reports from the failure sites (ElevenLabs requests, Piper processes, downloads) through the
 *     static {@link #error}/{@link #warn} methods. These also write the line to the normal client log.</li>
 *     <li>Every other WARN/ERROR line logged under {@code dev.phyce.naturalspeech}, captured by
 *     {@link PluginLogAppender} between {@link #startCapture()} and {@link #stopCapture()}.</li>
 * </ul>
 *
 * <p>Holds at most {@link #MAX_ENTRIES} entries, collapses identical consecutive entries into one with a repeat count,
 * and removes the ElevenLabs API key from anything it stores. Thread-safe; listeners are called on the thread that
 * recorded the entry.
 */
@Slf4j
@Singleton
public class PluginErrorLog {
	public static final int MAX_ENTRIES = 200;
	private static final int MAX_MESSAGE_LENGTH = 300;
	private static final int MAX_DETAILS_LENGTH = 6000;
	private static final int MIN_REDACTED_KEY_LENGTH = 8;
	private static final String REDACTED_KEY = "[API key removed]";

	// Static access for the engine classes that are built with "new" rather than by Guice.
	private static volatile PluginErrorLog instance;

	private final NaturalSpeechConfig config;
	private final Object lock = new Object();
	// oldest first
	private final ArrayDeque<ErrorLogEntry> entries = new ArrayDeque<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
	private long nextId = 1;
	private int unseenCount = 0;
	@CheckForNull
	private PluginLogAppender appender;

	@Inject
	PluginErrorLog(NaturalSpeechConfig config) {
		this.config = config;
		instance = this;
	}

	//<editor-fold desc="> Reporting">
	public static void error(ErrorSource source, String message, @CheckForNull String details) {
		report(ErrorLogEntry.Level.ERROR, source, message, details, null);
	}

	public static void error(ErrorSource source, String message, @CheckForNull String details,
		@CheckForNull Throwable cause) {
		report(ErrorLogEntry.Level.ERROR, source, message, details, cause);
	}

	public static void warn(ErrorSource source, String message, @CheckForNull String details) {
		report(ErrorLogEntry.Level.WARN, source, message, details, null);
	}

	public static void warn(ErrorSource source, String message, @CheckForNull String details,
		@CheckForNull Throwable cause) {
		report(ErrorLogEntry.Level.WARN, source, message, details, cause);
	}

	private static void report(ErrorLogEntry.Level level, ErrorSource source, String message,
		@CheckForNull String details, @CheckForNull Throwable cause) {
		PluginErrorLog errorLog = instance;
		if (errorLog != null) {
			message = errorLog.redact(message);
			details = errorLog.redact(details);
		}

		// Written through this class's logger, which PluginLogAppender skips, so the entry is not recorded twice.
		String line = "[" + source + "] " + message + (details == null ? "" : "\n" + details);
		if (level == ErrorLogEntry.Level.ERROR) {
			if (cause != null) log.error(line, cause);
			else log.error(line);
		}
		else {
			if (cause != null) log.warn(line, cause);
			else log.warn(line);
		}

		if (errorLog != null) {
			String fullDetails = details;
			if (cause != null) {
				String trace = errorLog.redact(ErrorText.stackTrace(cause));
				fullDetails = details == null ? trace : details + "\n\n" + trace;
			}
			errorLog.add(level, source, message, fullDetails);
		}
	}

	/**
	 * Records a line captured from the plugin's own loggers. Called by {@link PluginLogAppender}.
	 */
	void addCaptured(ErrorLogEntry.Level level, ErrorSource source, String message, @CheckForNull String details) {
		add(level, source, redact(message), redact(details));
	}

	private void add(ErrorLogEntry.Level level, ErrorSource source, String message, @CheckForNull String details) {
		long now = System.currentTimeMillis();
		String line = ErrorText.oneLine(message, MAX_MESSAGE_LENGTH);
		if (line.isEmpty()) line = "(no message)";
		String detailText = details == null || details.isBlank() ? null : ErrorText.truncate(details, MAX_DETAILS_LENGTH);

		synchronized (lock) {
			ErrorLogEntry last = entries.peekLast();
			if (last != null && last.isRepeatOf(level, source, line)) {
				entries.pollLast();
				entries.addLast(last.repeated(now, detailText));
			}
			else {
				entries.addLast(new ErrorLogEntry(nextId++, now, now, level, source, line, detailText, 1));
				while (entries.size() > MAX_ENTRIES) {
					entries.pollFirst();
				}
			}
			unseenCount++;
		}
		notifyListeners();
	}

	@CheckForNull
	private String redact(@CheckForNull String text) {
		if (text == null || text.isEmpty()) return text;
		String apiKey;
		try {
			apiKey = config.elevenLabsApiKey();
		} catch (RuntimeException e) {
			return text;
		}
		if (apiKey == null) return text;
		apiKey = apiKey.trim();
		if (apiKey.length() < MIN_REDACTED_KEY_LENGTH || !text.contains(apiKey)) return text;
		return text.replace(apiKey, REDACTED_KEY);
	}
	//</editor-fold>

	//<editor-fold desc="> Capture lifecycle">

	/**
	 * Starts capturing WARN/ERROR lines from the plugin's loggers. Safe to call more than once.
	 */
	public void startCapture() {
		stopCapture();
		try {
			appender = PluginLogAppender.attach(this);
		} catch (LinkageError | RuntimeException e) {
			// Not running on Logback, only the structured reports will show up.
			appender = null;
			log.debug("Could not attach the error log appender", e);
		}
	}

	public void stopCapture() {
		PluginLogAppender current = appender;
		appender = null;
		if (current == null) return;
		try {
			current.detach();
		} catch (LinkageError | RuntimeException e) {
			log.debug("Could not detach the error log appender", e);
		}
	}
	//</editor-fold>

	//<editor-fold desc="> Reading">

	/**
	 * @return a snapshot of the entries, newest first.
	 */
	public List<ErrorLogEntry> getEntries() {
		synchronized (lock) {
			List<ErrorLogEntry> snapshot = new ArrayList<>(entries.size());
			Iterator<ErrorLogEntry> newestFirst = entries.descendingIterator();
			while (newestFirst.hasNext()) {
				snapshot.add(newestFirst.next());
			}
			return snapshot;
		}
	}

	/**
	 * @return how many errors were recorded since {@link #markSeen()} was last called.
	 */
	public int getUnseenCount() {
		synchronized (lock) {
			return unseenCount;
		}
	}

	public void markSeen() {
		synchronized (lock) {
			unseenCount = 0;
		}
	}

	public void clear() {
		synchronized (lock) {
			entries.clear();
			unseenCount = 0;
		}
		notifyListeners();
	}

	public void addListener(Runnable listener) {
		listeners.add(listener);
	}

	public void removeListener(Runnable listener) {
		listeners.remove(listener);
	}

	private void notifyListeners() {
		for (Runnable listener : listeners) {
			try {
				listener.run();
			} catch (RuntimeException e) {
				// debug only, a WARN here would be captured and call the listener again
				log.debug("Error log listener failed", e);
			}
		}
	}
	//</editor-fold>
}
