package dev.phyce.naturalspeech.tts;

public final class MagicUsernames {
	public static final String SYSTEM = "&system";
	public static final String GLOBAL_NPC = "&globalnpc";
	public static final String LOCAL_USER = "&localuser";
	public static final String DIALOG = "&dialog";
	public static final String CLAN_CHAT = "&clanchat";
	public static final String FRIENDS_CHAT = "&friendschat";
	public static final String TWITCH = "&twitch";
	public static final String NARRATOR = "&narrator";
	public static final String BOOK = "&book";

	public static final String VOICE_EXPLORER = "&VoiceExplorer";

	public static boolean isMagicUsername(String username) {
		return username.startsWith("&");
	}
}
