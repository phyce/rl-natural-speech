package dev.phyce.naturalspeech.helpers;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import dev.phyce.naturalspeech.NaturalSpeechPlugin;
import dev.phyce.naturalspeech.enums.LoggerLevel;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.LoggerFactory;

/**
 * Sets the level of the plugin's package logger. Shared by startup, the "Logging level" setting and ::nslogger.
 */
@Slf4j
public final class PluginLoggerLevel {

	private PluginLoggerLevel() {}

	/**
	 * Sets the plugin's logger level. Does nothing if the logger is already at that level.
	 *
	 * @return true if the level changed.
	 */
	public static boolean apply(LoggerLevel loggerLevel) {
		Logger logger = getLogger();
		if (logger.getLevel() == loggerLevel.getLevel()) return false;

		logger.setLevel(loggerLevel.getLevel());
		log.info("Logger level set to {}", loggerLevel);
		return true;
	}

	/**
	 * @return the plugin's current logger level.
	 */
	public static Level current() {
		return getLogger().getLevel();
	}

	private static Logger getLogger() {
		return (Logger) LoggerFactory.getLogger(NaturalSpeechPlugin.class.getPackageName());
	}
}
