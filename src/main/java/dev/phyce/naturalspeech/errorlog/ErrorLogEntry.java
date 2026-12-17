package dev.phyce.naturalspeech.errorlog;

import javax.annotation.CheckForNull;
import lombok.Value;

/**
 * One line in the error log. Identical consecutive errors are collapsed into one entry with a repeat count.
 */
@Value
public class ErrorLogEntry {
	public enum Level {
		ERROR,
		WARN
	}

	long id;
	long firstTimeMillis;
	long lastTimeMillis;
	Level level;
	ErrorSource source;
	String message;
	@CheckForNull
	String details;
	int count;

	boolean isRepeatOf(Level level, ErrorSource source, String message) {
		return this.level == level && this.source == source && this.message.equals(message);
	}

	ErrorLogEntry repeated(long timeMillis, @CheckForNull String newDetails) {
		return new ErrorLogEntry(id, firstTimeMillis, timeMillis, level, source, message,
			newDetails != null ? newDetails : details, count + 1);
	}
}
