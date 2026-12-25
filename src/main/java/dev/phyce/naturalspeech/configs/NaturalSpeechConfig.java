package dev.phyce.naturalspeech.configs;

import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.tts.SpeechSpeed;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(CONFIG_GROUP)
public interface NaturalSpeechConfig extends Config {

	String CONFIG_GROUP = "Natural Speech";

	final class ConfigKeys {
		public static final String PERSONAL_VOICE = "personalVoice";
		public static final String GLOBAL_NPC_VOICE = "globalNpcVoice";
		public static final String SYSTEM_VOICE = "systemVoice";
		public static final String CLAN_CHAT_VOICE = "clanChatVoice";
		public static final String FRIENDS_CHAT_VOICE = "friendsChatVoice";
		public static final String TWITCH_VOICE = "twitchVoice";
		public static final String NARRATOR_VOICE = "narratorVoice";
		public static final String NARRATE_EXAMINE = "narrateExamine";
		public static final String READ_BOOKS_ALOUD = "readBooksAloud";
		public static final String SHOW_READING_BUTTONS = "showReadingButtons";
		public static final String SAVE_BOOKS_TO_LIBRARY = "saveBooksToLibrary";
		public static final String MUTE_OTHERS_DURING_NARRATION = "muteOthersDuringNarration";
		public static final String OTHERS_VOLUME_DURING_NARRATION = "othersVolumeDuringNarration";
		public static final String AUTO_START = "autoStart";
		public static final String DISTANCE_FADE = "distanceFade";
		public static final String MASTER_VOLUME = "masterVolume";
		public static final String SPEECH_GENERATION = "Speech generation";
		public static final String SPEECH_GENERATION_HINT = "speechGenerationHint";
		public static final String PUBLIC_CHAT = "publicChat";
		public static final String PRIVATE_CHAT = "privateChat";
		public static final String PRIVATE_OUT_CHAT = "privateOutChat";
		public static final String FRIENDS_CHAT = "friendsChat";
		public static final String CLAN_CHAT = "clanChat";
		public static final String CLAN_GUEST_CHAT = "clanGuestChat";
		public static final String GIM_CHAT = "groupIronmanChat";
		public static final String FRIENDS_ONLY_MODE = "friendsOnlyMode";
		public static final String EXAMINE_CHAT = "examineChat";
		public static final String NPC_OVERHEAD = "npcOverhead";
		public static final String DIALOG = "dialog";
		public static final String PLAYER_DIALOG = "playerDialog";
		public static final String REQUESTS = "requests";
		public static final String SYSTEM_MESSAGES = "systemMessages";
		public static final String LOGIN_LOGOUT = "loginLogout";
		public static final String TWITCH_CHAT = "twitchChat";
		public static final String MUTE_GRAND_EXCHANGE = "muteGrandExchange";
		public static final String MUTE_MASTERING_MIXOLOGY = "muteMasteringMixology";
		public static final String MUTE_SELF = "muteSelf";
		public static final String MUTE_OTHERS = "muteOthers";
		public static final String MUTE_LEVEL_THRESHOLD = "muteLevelThreshold";
		public static final String MUTE_CROWDS = "muteCrowds";
		public static final String SHORTENED_PHRASES = "shortenedPhrases";
		public static final String COMMON_ABBREVIATIONS = "commonAbbreviations";
		public static final String DIALOG_TEXT_REPLACEMENTS = "dialogTextReplacements";
		public static final String HOLD_SHIFT_RIGHT_CLICK_MENU = "holdShiftRightClickMenu";
		public static final String FRIENDS_VOLUME_BOOST = "friendsVolumeBoost";
		public static final String CUT_OFF_DIALOG_ON_SKIP = "cutOffDialogOnSkip";
		public static final String MESSAGE_DUPLICATE_SUPPRESSOR = "messageDuplicateSuppressor";
		public static final String SEQUENTIAL_PLAYBACK = "sequentialPlayback";
		public static final String SEQUENTIAL_PLAYBACK_QUEUE_SIZE = "sequentialPlaybackQueueSize";
		public static final String ELEVENLABS_API_KEY = "elevenLabsApiKey";
		public static final String ELEVENLABS_CACHE = "elevenLabsCache";
		public static final String ELEVENLABS_CACHE_SIZE = "elevenLabsCacheSize";
		public static final String PIPER_SPEED = "piperSpeed";
		public static final String ELEVENLABS_SPEED = "elevenLabsSpeed";
		public static final String SHOW_SIDEBAR_ICON = "showSidebarIcon";
	}

	//<editor-fold desc="> General Settings">
	@ConfigSection(
		name="General",
		description="General settings",
		position=0
	)
	String generalSettingsSection = "generalSettingsSection";

	@ConfigSection(
		name="Voice overrides",
		description="Specify voices for channels and types of messages",
		position=1
	)
	String voiceOverridesSection = "voiceOverridesSection";

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.PERSONAL_VOICE,
		name="Personal voice ID",
		description="Choose one of the voices for your character, example: libritts:0",
		section=voiceOverridesSection

	)
	default String personalVoiceID() {
		return "";
	}

	@ConfigItem(
		position=2,
		keyName=ConfigKeys.GLOBAL_NPC_VOICE,
		name="Global default NPC voice",
		description="Choose one of the voices for all NPCs, example: libritts:0",
		section=voiceOverridesSection
	)
	default String globalNpcVoice() {
		return "";
	}

	@ConfigItem(
		position=3,
		keyName=ConfigKeys.SYSTEM_VOICE,
		name="System message voice",
		description="Choose one of the voices for system messages, example: libritts:0",
		section=voiceOverridesSection

	)
	default String systemVoice() {
		return "libritts:1";
	}

	@ConfigItem(
		position=4,
		keyName=ConfigKeys.TWITCH_VOICE,
		name="Twitch chat voice",
		description="Choose one of the voices for Twitch chat, example: libritts:0",
		section=voiceOverridesSection
	)
	default String twitchVoice() {
		return "";
	}

	@ConfigItem(
		position=5,
		keyName=ConfigKeys.CLAN_CHAT_VOICE,
		name="Clan chat voice",
		description="Voice for clan members without a custom voice, example: libritts:0",
		section=voiceOverridesSection
	)
	default String clanChatVoice() {
		return "";
	}

	@ConfigItem(
		position=6,
		keyName=ConfigKeys.FRIENDS_CHAT_VOICE,
		name="Friends chat voice",
		description="Voice for friends chat members without a custom voice, example: libritts:0",
		section=voiceOverridesSection
	)
	default String friendsChatVoice() {
		return "";
	}

	@ConfigItem(
		position=7,
		keyName=ConfigKeys.NARRATOR_VOICE,
		name="Narrator voice",
		description="Choose one voice for message boxes and books, example: libritts:0",
		section=voiceOverridesSection
	)
	default String narratorVoice() {
		return "";
	}

	@ConfigItem(
		position=5,
		keyName=ConfigKeys.AUTO_START,
		name="Autostart the TTS engines",
		description="Start the text-to-speech engines when the plugin loads.",
		section=generalSettingsSection
	)
	default boolean autoStart() {return true;}

	@ConfigItem(
		position=6,
		keyName=ConfigKeys.DISTANCE_FADE,
		name="Fade distant sound",
		description="Players standing further away will sound quieter.",
		section=generalSettingsSection

	)
	default boolean distanceFadeEnabled() {
		return true;
	}

	@ConfigItem(
		position=7,
		keyName=ConfigKeys.MASTER_VOLUME,
		name="Master volume control",
		description="Volume percentage",
		section=generalSettingsSection

	)
	@Range(min=0, max=100)
	default int masterVolume() {
		return 100;
	}

	@ConfigItem(
		position=8,
		keyName=ConfigKeys.FRIENDS_VOLUME_BOOST,
		name="Friends volume boost",
		description="Volume boost percentage",
		section=generalSettingsSection
	)
	@Range(min=0, max=100)
	default int friendsVolumeBoost() {
		return 0;
	}

	@ConfigItem(
		position=9,
		keyName=ConfigKeys.HOLD_SHIFT_RIGHT_CLICK_MENU,
		name="Hold shift for right-click menu",
		description="Only show the right-click menu when holding shift.",
		section=generalSettingsSection
	)
	default boolean holdShiftRightClickMenu() {
		return false;
	}

	@ConfigItem(
		position=10,
		keyName=ConfigKeys.CUT_OFF_DIALOG_ON_SKIP,
		name="Interrupt dialog when skipping",
		description="Immediately play the next audio clip upon dialog skip",
		section=generalSettingsSection
	)
	default boolean cutOffDialogOnSkip() {
		return false;
	}

	@ConfigItem(
		position=12,
		keyName=ConfigKeys.SEQUENTIAL_PLAYBACK,
		name="Single public message queue",
		description="Play one message at a time",
		section=generalSettingsSection
	)
	default boolean sequentialPlaybackEnabled() {
		return false;
	}

	@ConfigItem(
		position=13,
		keyName=ConfigKeys.SEQUENTIAL_PLAYBACK_QUEUE_SIZE,
		name="Max queued messages",
		description="How many messages to keep in the queue when single message queue is enabled",
		section=generalSettingsSection
	)
	@Range(min=1, max=200)
	default int sequentialPlaybackQueueSize() {
		return 30;
	}

	@ConfigItem(
		position=14,
		keyName=ConfigKeys.PIPER_SPEED,
		name="Piper speed",
		description="How fast Piper voices talk, from 25% to 200%",
		section=generalSettingsSection
	)
	@Units(Units.PERCENT)
	@Range(min=SpeechSpeed.MIN_PIPER_PERCENT, max=SpeechSpeed.MAX_PIPER_PERCENT)
	default int piperSpeed() {
		return SpeechSpeed.DEFAULT_PERCENT;
	}

	@ConfigItem(
		position=15,
		keyName=ConfigKeys.ELEVENLABS_SPEED,
		name="ElevenLabs speed",
		description="How fast ElevenLabs voices talk, from 70% to 120%",
		section=generalSettingsSection
	)
	@Units(Units.PERCENT)
	@Range(min=SpeechSpeed.MIN_ELEVENLABS_PERCENT, max=SpeechSpeed.MAX_ELEVENLABS_PERCENT)
	default int elevenLabsSpeed() {
		return SpeechSpeed.DEFAULT_PERCENT;
	}

	@ConfigItem(
		position=16,
		keyName=ConfigKeys.SHOW_SIDEBAR_ICON,
		name="Show sidebar icon",
		description="Show the Natural Speech button in the sidebar",
		section=generalSettingsSection
	)
	default boolean showSidebarIcon() {
		return true;
	}

	//</editor-fold>

	@ConfigSection(
		name="Narrator",
		description="Narrator settings",
		position=2
	)
	String narratorSection = "narratorSection";

	@ConfigItem(
		position=0,
		keyName=ConfigKeys.NARRATE_EXAMINE,
		name="Narrate examine text",
		description="Read examine text in the narrator voice instead of yours",
		section=narratorSection
	)
	default boolean narrateExamine() {
		return false;
	}

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.READ_BOOKS_ALOUD,
		name="Auto read books on open",
		description="Start reading a book, letter or note aloud when you open it",
		section=narratorSection
	)
	default boolean readBooksAloud() {
		return false;
	}

	@ConfigItem(
		position=2,
		keyName=ConfigKeys.SHOW_READING_BUTTONS,
		name="Show Read aloud button",
		description="Show the reading buttons on an open book, letter or note",
		section=narratorSection
	)
	default boolean showReadingButtons() {
		return true;
	}

	@ConfigItem(
		position=3,
		keyName=ConfigKeys.SAVE_BOOKS_TO_LIBRARY,
		name="Save books to Library",
		description="Add every book, letter or note you open to your Library",
		section=narratorSection
	)
	default boolean saveBooksToLibrary() {
		return true;
	}

	@ConfigItem(
		position=4,
		keyName=ConfigKeys.MUTE_OTHERS_DURING_NARRATION,
		name="Mute other voices",
		description="Mute every other voice while the narrator talks",
		section=narratorSection
	)
	default boolean muteOthersDuringNarration() {
		return false;
	}

	@ConfigItem(
		position=5,
		keyName=ConfigKeys.OTHERS_VOLUME_DURING_NARRATION,
		name="Other voices volume",
		description="Volume of other voices while the narrator talks, if not muted",
		section=narratorSection
	)
	@Units(Units.PERCENT)
	@Range(min=0, max=100)
	default int othersVolumeDuringNarration() {
		return 30;
	}

	//<editor-fold desc="> Speech Generation Settings">
	@ConfigSection(
		name=ConfigKeys.SPEECH_GENERATION,
		description="Settings to choose which messages should be played",
		position=3
	)
	String ttsOptionsSection = "ttsOptionsSection";

	@ConfigItem(
		keyName=ConfigKeys.PUBLIC_CHAT,
		name="Public messages",
		description="Enable text-to-speech to the public chat messages.",
		section=ttsOptionsSection,
		position=1
	)
	default boolean publicChatEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.PRIVATE_CHAT,
		name="Private received messages",
		description="Enable text-to-speech to the received private chat messages.",
		section=ttsOptionsSection,
		position=2
	)
	default boolean privateChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.PRIVATE_OUT_CHAT,
		name="Private sent out messages",
		description="Enable text-to-speech to the sent out private chat messages.",
		section=ttsOptionsSection
		,
		position=3
	)
	default boolean privateOutChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.FRIENDS_CHAT,
		name="Friends chat",
		description="Enable text-to-speech to friends chat messages.",
		section=ttsOptionsSection,
		position=4
	)
	default boolean friendsChatEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.CLAN_CHAT,
		name="Clan chat",
		description="Enable text-to-speech to the clan chat messages.",
		section=ttsOptionsSection,
		position=5
	)
	default boolean clanChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.CLAN_GUEST_CHAT,
		name="Guest clan chat",
		description="Enable text-to-speech to the guest clan chat messages.",
		section=ttsOptionsSection,
		position=6
	)
	default boolean clanGuestChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.GIM_CHAT,
		name="Group Ironman chat",
		description="Enable text-to-speech to the group ironman chat messages.",
		section=ttsOptionsSection,
		position=6
	)
	default boolean groupIronmanChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.EXAMINE_CHAT,
		name="Examine text",
		description="Enable text-to-speech to the 'Examine' messages.",
		section=ttsOptionsSection,
		position=7
	)
	default boolean examineChatEnabled() {
		return true;
	}

	//	@ConfigItem(
	//		keyName="playerOverhead",
	//		name="Player overhead dialog",
	//		description="Enable text-to-speech to overhead text that is not a message.",
	//		section=ttsOptionsSection,
	//		position=8
	//	)
	//	default boolean playerOverheadEnabled() {
	//		return true;
	//	}

	@ConfigItem(
		keyName=ConfigKeys.NPC_OVERHEAD,
		name="NPC overhead dialog",
		description="Enable text-to-speech to the overhead dialog for NPCs.",
		section=ttsOptionsSection,
		position=9
	)
	default boolean npcOverheadEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.DIALOG,
		name="NPC dialogs",
		description="Enable text-to-speech for NPC dialog text.",
		section=ttsOptionsSection,
		position=10
	)
	default boolean npcDialogEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.PLAYER_DIALOG,
		name="Player dialogs",
		description="Enable text-to-speech for your own dialog lines.",
		section=ttsOptionsSection,
		position=11
	)
	default boolean playerDialogEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.REQUESTS,
		name="Trade/Challenge requests",
		description="Enable text-to-speech to trade and challenge requests.",
		section=ttsOptionsSection,
		position=12
	)
	default boolean requestsEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.SYSTEM_MESSAGES,
		name="System messages",
		description="Generate text-to-speech to game's messages",
		section=ttsOptionsSection,
		position=13
	)
	default boolean systemMesagesEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.LOGIN_LOGOUT,
		name="Login/logout notifications",
		description="Enable text-to-speech for login/logout notifications",
		section=ttsOptionsSection,
		position=14
	)
	default boolean loginLogoutEnabled() {
		return true;
	}

	@ConfigItem(
		keyName=ConfigKeys.TWITCH_CHAT,
		name="Twitch chat plugin",
		description="Generate text-to-speech of messages received via the RuneLite Twitch plugin.",
		section=ttsOptionsSection,
		position=15
	)
	default boolean twitchChatEnabled() {
		return false;
	}

	@ConfigItem(
		keyName=ConfigKeys.SPEECH_GENERATION_HINT,
		name="<html><body style='width:150px'>To choose which engine speaks each message type, open the Natural Speech panel.</body></html>",
		description="",
		section=ttsOptionsSection,
		position=16
	)
	default void speechGenerationHint() {}

	//</editor-fold>

	//<editor-fold desc="> Mute Options">
	@ConfigSection(
		name="Mute",
		description="Change mute settings here",
		position=4
	)
	String muteOptionsSection = "muteOptionsSection";

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.MUTE_OTHERS,
		name="Others",
		description="Do not generate text-to-speech for messages from other players.",
		section=muteOptionsSection

	)
	default boolean muteOthers() {
		return false;
	}

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.FRIENDS_ONLY_MODE,
		name="Friends only mode",
		description="Only generate text-to-speech for friends.",
		section=muteOptionsSection
	)
	default boolean friendsOnlyMode() {
		return false;
	}

	@ConfigItem(
		position=2,
		keyName=ConfigKeys.MUTE_SELF,
		name="Yourself",
		description="Do not generate text-to-speech for messages that you send.",
		section=muteOptionsSection

	)
	default boolean muteSelf() {
		return false;
	}

	@ConfigItem(
		position=3,
		keyName=ConfigKeys.MUTE_GRAND_EXCHANGE,
		name="Grand Exchange",
		description="Disable text-to-speech in the grand exchange area.",
		section=muteOptionsSection
	)
	default boolean muteGrandExchange() {
		return true;
	}

	@ConfigItem(
		position=4,
		keyName=ConfigKeys.MUTE_MASTERING_MIXOLOGY,
		name="Mastering Mixology",
		description="Do not read game messages and rewards in the Mastering Mixology lab.",
		section=muteOptionsSection
	)
	default boolean muteMasteringMixology() {
		return true;
	}

	@ConfigItem(
		position=5,
		keyName=ConfigKeys.MESSAGE_DUPLICATE_SUPPRESSOR,
		name="Duplicate messages",
		description="Prevents the same message from being constantly spammed",
		section=muteOptionsSection
	)
	default boolean messageDuplicateSuppressorEnabled() {
		return true;
	}


	@ConfigItem(
		position=6,
		keyName=ConfigKeys.MUTE_LEVEL_THRESHOLD,
		name="Below level",
		description="Do not generate text-to-speech for messages from players with levels lower than this value.",
		section=muteOptionsSection
	)
	@Range(min=3, max=126)
	default int muteLevelThreshold() {
		return 3;
	}

	@ConfigItem(
		position=7,
		keyName=ConfigKeys.MUTE_CROWDS,
		name="Crowds larger than",
		description="When there are more players than the specified number around you, TTS will not trigger. 0 for no limit.",
		section=muteOptionsSection
	)
	default int muteCrowds() {
		return 0;
	}

	//</editor-fold>

	//<editor-fold desc="> Other Settings">
	@ConfigSection(
		name="Other",
		description="Other settings",
		position=6
	)
	String otherOptionsSection = "otherOptionsSection";

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.COMMON_ABBREVIATIONS,
		name="Use common abbreviations",
		description="Enable commonly used abbreviations",
		section=otherOptionsSection
	)
	default boolean useCommonAbbreviations() {
		return true;
	}

	@ConfigItem(
		position=2,
		keyName=ConfigKeys.DIALOG_TEXT_REPLACEMENTS,
		name="Use for dialogs",
		description="Enable abbreviations for in-game dialogs",
		section=otherOptionsSection
	)
	default boolean dialogTextReplacementsEnabled() {
		return true;
	}

	@ConfigItem(
		position=3,
		keyName=ConfigKeys.SHORTENED_PHRASES,
		name="Custom abbreviations",
		description="One per line. Example: wth=what the hell",
		section=otherOptionsSection
	)
	default String shortenedPhrases() {
		return "wth=what the hell\n" +
			"iknami=my friend\n" +
			"kuani=excellent\n" +
			"nilsal=hello\n" +
			"tetamo=oh no\n" +
			"timoiva=goodbye\n";
	}
	//</editor-fold>

	//<editor-fold desc="> ElevenLabs Settings">
	@ConfigSection(
		name="ElevenLabs",
		description="ElevenLabs settings",
		position=5
	)
	String elevenLabsSection = "elevenLabsSection";

	@ConfigItem(
		position=1,
		keyName=ConfigKeys.ELEVENLABS_API_KEY,
		name="API key",
		description="Your ElevenLabs API key",
		warning="This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers",
		secret=true,
		section=elevenLabsSection
	)
	default String elevenLabsApiKey() {
		return "";
	}

	@ConfigItem(
		position=2,
		keyName=ConfigKeys.ELEVENLABS_CACHE,
		name="Cache audio",
		description="Reuse audio for repeated lines instead of generating it again",
		section=elevenLabsSection
	)
	default boolean elevenLabsCacheEnabled() {
		return true;
	}

	@ConfigItem(
		position=3,
		keyName=ConfigKeys.ELEVENLABS_CACHE_SIZE,
		name="Cache size (MB)",
		description="Maximum disk space used by cached audio",
		section=elevenLabsSection
	)
	@Range(min=32, max=16384)
	default int elevenLabsCacheSize() {
		return 256;
	}
	//</editor-fold>
}
