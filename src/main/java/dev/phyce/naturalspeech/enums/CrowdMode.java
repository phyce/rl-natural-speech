package dev.phyce.naturalspeech.enums;

public enum CrowdMode {
	MUTE("Mute"),
	LOWER_VOLUME("Lower volume");

	private final String label;

	CrowdMode(String label) {
		this.label = label;
	}

	@Override
	public String toString() {
		return label;
	}
}
