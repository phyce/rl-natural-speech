package dev.phyce.naturalspeech.enums;

public enum WhileInDialog {
	NORMAL("Normal"),
	QUIETER("Quieter"),
	MUTE_OTHER_SPEECH("Mute other speech");

	private final String label;

	WhileInDialog(String label) {
		this.label = label;
	}

	@Override
	public String toString() {
		return label;
	}
}
