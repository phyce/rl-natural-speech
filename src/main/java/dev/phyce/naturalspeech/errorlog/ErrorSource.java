package dev.phyce.naturalspeech.errorlog;

/**
 * Which part of the plugin an error log entry came from.
 */
public enum ErrorSource {
	PIPER("Piper"),
	ELEVENLABS("ElevenLabs"),
	DOWNLOAD("Download"),
	PLUGIN("Plugin");

	private static final String PLUGIN_PACKAGE = "dev.phyce.naturalspeech.";

	private final String label;

	ErrorSource(String label) {
		this.label = label;
	}

	/**
	 * Guesses the source of a captured log line from the name of the logger that wrote it.
	 */
	static ErrorSource fromLoggerName(String loggerName) {
		if (loggerName.startsWith(PLUGIN_PACKAGE + "tts.piper")) return PIPER;
		if (loggerName.startsWith(PLUGIN_PACKAGE + "tts.elevenlabs")) return ELEVENLABS;
		if (loggerName.startsWith(PLUGIN_PACKAGE + "downloader")) return DOWNLOAD;
		return PLUGIN;
	}

	@Override
	public String toString() {
		return label;
	}
}
