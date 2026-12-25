package dev.phyce.naturalspeech.tts;

public interface SpeechFailureListener {
	void onTooManyRequests(long retryAtMillis);

	void onFailed();
}
