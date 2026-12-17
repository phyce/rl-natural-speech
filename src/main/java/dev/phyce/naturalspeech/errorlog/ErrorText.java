package dev.phyce.naturalspeech.errorlog;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import javax.annotation.CheckForNull;
import javax.net.ssl.SSLException;

/**
 * Text helpers for building short, readable error log entries.
 */
public final class ErrorText {
	private static final int MAX_STACK_TRACE_LENGTH = 4000;

	private ErrorText() {}

	/**
	 * A short, human readable reason for an exception, e.g. "could not resolve api.elevenlabs.io (are you offline?)".
	 */
	public static String describe(Throwable e) {
		String message = e.getMessage();
		if (e instanceof UnknownHostException) {
			return "could not resolve " + (message != null ? message : "host") + " (are you offline?)";
		}
		if (e instanceof SocketTimeoutException) {
			return "timed out" + (message != null && !message.equalsIgnoreCase("timeout") ? " (" + message + ")" : "");
		}
		if (e instanceof ConnectException) {
			return "could not connect" + (message != null ? " (" + message + ")" : "");
		}
		if (e instanceof SSLException) {
			return "secure connection failed" + (message != null ? " (" + message + ")" : "");
		}
		if (e instanceof AccessDeniedException) {
			return "permission denied: " + ((AccessDeniedException) e).getFile();
		}
		if (e instanceof NoSuchFileException) {
			return "file or folder not found: " + ((NoSuchFileException) e).getFile();
		}
		if (e instanceof FileSystemException) {
			FileSystemException fse = (FileSystemException) e;
			return fse.getReason() != null ? fse.getReason() + ": " + fse.getFile() : String.valueOf(fse.getFile());
		}
		if (message == null || message.isBlank()) return e.getClass().getSimpleName();
		return message;
	}

	/**
	 * Squashes whitespace and line breaks into single spaces and caps the length.
	 */
	public static String oneLine(@CheckForNull String text, int maxLength) {
		if (text == null) return "";
		return truncate(text.replaceAll("\\s+", " ").trim(), maxLength);
	}

	public static String truncate(@CheckForNull String text, int maxLength) {
		if (text == null) return "";
		if (text.length() <= maxLength) return text;
		return text.substring(0, Math.max(0, maxLength - 3)) + "...";
	}

	public static String stackTrace(Throwable e) {
		StringWriter writer = new StringWriter();
		e.printStackTrace(new PrintWriter(writer));
		return truncate(writer.toString().trim(), MAX_STACK_TRACE_LENGTH);
	}
}
