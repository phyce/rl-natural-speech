package dev.phyce.naturalspeech.tts;

import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.enums.SpeechType;

/**
 * Per-message volume on top of master volume, as the percentage given to
 * {@link TextToSpeech#speakAtVolume(VoiceID, String, int, int, int, String)}: 100 leaves the message unchanged.
 */
public final class SpeechVolume {

	private SpeechVolume() {}

	/**
	 * The System, Player or NPC volume setting that applies to this kind of speech.
	 */
	public static int categoryPercent(NaturalSpeechConfig config, SpeechType type) {
		switch (type) {
			// chat typed by players, including your own messages and Twitch chat
			case PUBLIC_CHAT:
			case PRIVATE_CHAT:
			case PRIVATE_OUT_CHAT:
			case FRIENDS_CHAT:
			case CLAN_CHAT:
			case CLAN_GUEST_CHAT:
			case GROUP_IRONMAN_CHAT:
			case TWITCH_CHAT:
				return config.playerVolume();
			// NPC overhead text and the dialog box, both sides, so a conversation stays at one volume
			case NPC_OVERHEAD:
			case NPC_DIALOG:
			case PLAYER_DIALOG:
				return config.npcVolume();
			// everything else the game says: game messages, login/logout, examine text, trade requests
			default:
				return config.systemVolume();
		}
	}

	/**
	 * Lowers a volume percentage by the "When crowded, lower by" setting.
	 */
	public static int lowerForCrowd(NaturalSpeechConfig config, int volumePercent) {
		int reduction = Math.max(0, Math.min(100, config.crowdVolumeReduction()));
		return volumePercent * (100 - reduction) / 100;
	}
}
