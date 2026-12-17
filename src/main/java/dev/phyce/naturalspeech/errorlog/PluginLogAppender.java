package dev.phyce.naturalspeech.errorlog;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import javax.annotation.CheckForNull;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;

/**
 * Logback appender attached only to the plugin's own logger ({@code dev.phyce.naturalspeech}), so WARN and ERROR
 * lines written anywhere in the plugin also show up in the error log panel. It never sees RuneLite's or other
 * plugins' logging.
 */
class PluginLogAppender extends AppenderBase<ILoggingEvent> {
	private static final String PLUGIN_LOGGER = "dev.phyce.naturalspeech";
	private static final String APPENDER_NAME = "NaturalSpeechErrorLog";
	// PluginErrorLog writes its structured reports to the client log itself; they are already recorded.
	private static final String STRUCTURED_REPORT_LOGGER = PluginErrorLog.class.getName();
	private static final int MAX_STACK_TRACE_LENGTH = 4000;

	private final PluginErrorLog errorLog;
	@CheckForNull
	private Logger logger;

	private PluginLogAppender(PluginErrorLog errorLog) {
		this.errorLog = errorLog;
	}

	/**
	 * @return the attached appender, or null if the client isn't using Logback.
	 */
	@CheckForNull
	static PluginLogAppender attach(PluginErrorLog errorLog) {
		ILoggerFactory factory = LoggerFactory.getILoggerFactory();
		if (!(factory instanceof LoggerContext)) return null;

		LoggerContext context = (LoggerContext) factory;
		PluginLogAppender appender = new PluginLogAppender(errorLog);
		appender.setContext(context);
		appender.setName(APPENDER_NAME);
		appender.start();

		Logger pluginLogger = context.getLogger(PLUGIN_LOGGER);
		pluginLogger.addAppender(appender);
		appender.logger = pluginLogger;
		return appender;
	}

	void detach() {
		Logger pluginLogger = logger;
		logger = null;
		if (pluginLogger != null) pluginLogger.detachAppender(this);
		stop();
	}

	@Override
	protected void append(ILoggingEvent event) {
		if (!event.getLevel().isGreaterOrEqual(Level.WARN)) return;

		String loggerName = event.getLoggerName();
		if (loggerName == null || loggerName.equals(STRUCTURED_REPORT_LOGGER)) return;

		ErrorLogEntry.Level level =
			event.getLevel().isGreaterOrEqual(Level.ERROR) ? ErrorLogEntry.Level.ERROR : ErrorLogEntry.Level.WARN;

		String formatted = event.getFormattedMessage();
		if (formatted == null) formatted = "";
		formatted = formatted.trim();

		// first line is the entry, anything after it goes into the details
		int lineBreak = formatted.indexOf('\n');
		String message = lineBreak < 0 ? formatted : formatted.substring(0, lineBreak);

		StringBuilder details = new StringBuilder("Logged by ").append(simpleName(loggerName));
		if (lineBreak >= 0) details.append('\n').append(formatted.substring(lineBreak + 1).trim());

		IThrowableProxy throwable = event.getThrowableProxy();
		if (throwable != null) {
			if (message.isEmpty()) message = throwable.getClassName() + ": " + throwable.getMessage();
			details.append("\n\n")
				.append(ErrorText.truncate(ThrowableProxyUtil.asString(throwable).trim(), MAX_STACK_TRACE_LENGTH));
		}

		errorLog.addCaptured(level, ErrorSource.fromLoggerName(loggerName), message, details.toString());
	}

	private static String simpleName(String loggerName) {
		int dot = loggerName.lastIndexOf('.');
		return dot < 0 ? loggerName : loggerName.substring(dot + 1);
	}
}
