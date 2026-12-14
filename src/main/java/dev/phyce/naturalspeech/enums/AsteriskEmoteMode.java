package dev.phyce.naturalspeech.enums;

public enum AsteriskEmoteMode {
	READ_AS_IS("Read as-is"),
	SKIP("Skip them"),
	READ_WITHOUT_ASTERISKS("Read without asterisks");

	private final String label;

	AsteriskEmoteMode(String label) {
		this.label = label;
	}

	@Override
	public String toString() {
		return label;
	}
}
