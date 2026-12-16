package dev.phyce.naturalspeech.enums;

import ch.qos.logback.classic.Level;
import java.util.Arrays;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.Getter;

/**
 * Logging levels offered by the "Logging level" setting and the ::nslogger command.
 */
public enum LoggerLevel {
	ERROR(Level.ERROR),
	WARN(Level.WARN),
	INFO(Level.INFO),
	DEBUG(Level.DEBUG),
	TRACE(Level.TRACE);

	@Getter
	private final Level level;

	LoggerLevel(Level level) {
		this.level = level;
	}

	/**
	 * Case-insensitive lookup by name, e.g. "debug".
	 *
	 * @return the level, or null if the name is not one of the levels.
	 */
	@CheckForNull
	public static LoggerLevel parse(String name) {
		for (LoggerLevel value : values()) {
			if (value.name().equalsIgnoreCase(name)) return value;
		}
		return null;
	}

	/**
	 * @return all level names, e.g. "ERROR, WARN, INFO, DEBUG, TRACE".
	 */
	public static String names() {
		return Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", "));
	}
}
