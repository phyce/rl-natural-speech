package dev.phyce.naturalspeech;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.google.inject.Binder;
import com.google.inject.Inject;
import com.google.inject.Provides;
import dev.phyce.naturalspeech.books.BookCatalog;
import dev.phyce.naturalspeech.books.BookLibrary;
import dev.phyce.naturalspeech.books.BookPreloader;
import dev.phyce.naturalspeech.books.BookReader;
import dev.phyce.naturalspeech.books.LibraryAudio;
import dev.phyce.naturalspeech.books.ReadingControls;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import dev.phyce.naturalspeech.configs.NaturalSpeechRuntimeConfig;
import dev.phyce.naturalspeech.downloader.Downloader;
import dev.phyce.naturalspeech.helpers.PluginHelper;
import dev.phyce.naturalspeech.spamdetection.ChatFilterPluglet;
import dev.phyce.naturalspeech.spamdetection.SpamFilterPluglet;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.MuteManager;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import dev.phyce.naturalspeech.ui.panels.TopLevelPanel;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Filepath;
import net.runelite.client.util.ImageUtil;
import org.slf4j.LoggerFactory;


@Slf4j
@PluginDescriptor(name="Natural Speech", internalName="naturalspeech")
public class NaturalSpeechPlugin extends Plugin {

	private static final String LEGACY_CONFIG_GROUP = "NaturalSpeech";
	private static final String ELEVENLABS_CACHE_DIRECTORY = "elevenlabs-cache";
	private static final String LIBRARY_DIRECTORY = "library";
	private static final long SPEED_SETTLE_MILLIS = 1000;

	//<editor-fold desc="> RuneLite Dependencies">
	@Inject
	private ClientToolbar clientToolbar;
	@Inject
	private ConfigManager configManager;
	@Inject
	private Client client;
	@Inject
	private NaturalSpeechConfig config;
	@Inject
	private EventBus eventBus;
	@Inject
	private ClientThread clientThread;
	@Inject
	private OverlayManager overlayManager;
	@Inject
	private MouseManager mouseManager;
	@Inject
	private ScheduledExecutorService executor;

	//</editor-fold>

	//<editor-fold desc="> Internal Dependencies">
	private NaturalSpeechRuntimeConfig runtimeConfig;
	private VoiceManager voiceManager;
	private MuteManager muteManager;
	private TextToSpeech textToSpeech;
	private SpamFilterPluglet spamFilterPluglet;
	private ChatFilterPluglet chatFilterPluglet;
	private SpamDetection spamDetection;
	private SpeechEventHandler speechEventHandler;
	private MenuEventHandler menuEventHandler;
	private CommandExecutedEventHandler commandExecutedEventHandler;
	private BookLibrary bookLibrary;
	private BookReader bookReader;
	private BookPreloader bookPreloader;
	private ReadingControls readingControls;

	//</editor-fold>

	//<editor-fold desc="> Runtime Variables">
	private NavigationButton navButton;
	private ScheduledFuture<?> speedRestart;
	//</editor-fold>

	static {

		final Logger logger = (Logger) LoggerFactory.getLogger(NaturalSpeechPlugin.class.getPackageName());

		String result = System.getProperty("nslogger");
		if (result != null) {
			log.info("nslogger VM property found, setting logger level to {}", result);
			logger.setLevel(Level.valueOf(result));
		}
		else {
			logger.setLevel(Level.INFO);
		}
	}

	private TopLevelPanel topLevelPanel;

	//<editor-fold desc="> Override Methods">
	@Override
	public void configure(Binder binder) {
		// Instantiate PluginHelper early, Plugin relies on static PluginHelper::Instance
		// No cycling-dependencies back at NaturalSpeechPlugin allowed
		// quality-of-life abstraction for coding
		binder.bind(PluginHelper.class).asEagerSingleton();
		// Downloader has all dependencies from RuneLite, eager load
		binder.bind(Downloader.class).asEagerSingleton();
	}

	@Override
	public void startUp() {

		migrateLegacyConfigGroup();

		runtimeConfig = injector.getInstance(NaturalSpeechRuntimeConfig.class);
		textToSpeech = injector.getInstance(TextToSpeech.class);
		voiceManager = injector.getInstance(VoiceManager.class);
		muteManager = injector.getInstance(MuteManager.class);
		spamFilterPluglet = injector.getInstance(SpamFilterPluglet.class);
		chatFilterPluglet = injector.getInstance(ChatFilterPluglet.class);
		spamDetection = injector.getInstance(SpamDetection.class);

		// Abstracting the massive client event handlers into their own files
		speechEventHandler = injector.getInstance(SpeechEventHandler.class);
		menuEventHandler = injector.getInstance(MenuEventHandler.class);
		commandExecutedEventHandler = injector.getInstance(CommandExecutedEventHandler.class);
		bookLibrary = injector.getInstance(BookLibrary.class);
		bookReader = injector.getInstance(BookReader.class);
		bookPreloader = injector.getInstance(BookPreloader.class);
		readingControls = injector.getInstance(ReadingControls.class);

		// registers to eventbus, make sure to unregister on shutdown()
		eventBus.register(speechEventHandler);
		eventBus.register(menuEventHandler);
		eventBus.register(commandExecutedEventHandler);
		eventBus.register(spamFilterPluglet);
		eventBus.register(chatFilterPluglet);
		eventBus.register(bookReader);
		eventBus.register(bookPreloader);
		overlayManager.add(readingControls);
		mouseManager.registerMouseListener(readingControls);

		// Build panel and navButton
		{
			topLevelPanel = injector.getInstance(TopLevelPanel.class);
			final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "icon.png");
			navButton = NavigationButton.builder()
				.tooltip("Natural Speech")
				.icon(icon)
				.priority(1)
				.panel(topLevelPanel)
				.build();
			updateNavButton();
		}

		// Load ShortenedPhrases is a method that can be called later when configs are changed
		textToSpeech.loadShortenedPhrases();


		try {
			textToSpeech.setElevenLabsCacheDirectory(getPluginDirectory().joinSegment(ELEVENLABS_CACHE_DIRECTORY));
		} catch (IOException e) {
			log.error("Failed to open the ElevenLabs cache directory", e);
		}

		try {
			Filepath libraryDirectory = getPluginDirectory().joinSegment(LIBRARY_DIRECTORY);
			libraryDirectory.createDirectories();
			LibraryAudio libraryAudio = injector.getInstance(LibraryAudio.class);
			libraryAudio.load(libraryDirectory);
			bookLibrary.load(libraryDirectory);
			BookCatalog bookCatalog = injector.getInstance(BookCatalog.class);
			bookCatalog.load(libraryDirectory, () -> {
				bookLibrary.replaceOutdatedBooks(bookCatalog).forEach(libraryAudio::deleteBook);
				bookLibrary.findMissingKinds(bookCatalog);
			});
		} catch (IOException e) {
			log.error("Failed to open the book library directory", e);
		}

		if (config.autoStart()) {
			clientThread.invokeLater(textToSpeech::startAll);
		}

		updateConfigVoice(ConfigKeys.NARRATOR_VOICE, config.narratorVoice());
		updateConfigVoice(ConfigKeys.PERSONAL_VOICE, config.personalVoiceID());
		updateConfigVoice(ConfigKeys.GLOBAL_NPC_VOICE, config.globalNpcVoice());
		updateConfigVoice(ConfigKeys.SYSTEM_VOICE, config.systemVoice());
		updateConfigVoice(ConfigKeys.TWITCH_VOICE, config.twitchVoice());
		updateConfigVoice(ConfigKeys.CLAN_CHAT_VOICE, config.clanChatVoice());
		updateConfigVoice(ConfigKeys.FRIENDS_CHAT_VOICE, config.friendsChatVoice());

		log.info("NaturalSpeech plugin has started");
	}

	@Override
	public void shutDown() {
		// unregister eventBus so handlers do not run after shutdown.
		eventBus.unregister(speechEventHandler);
		eventBus.unregister(menuEventHandler);
		eventBus.unregister(commandExecutedEventHandler);
		eventBus.unregister(spamFilterPluglet);
		eventBus.unregister(chatFilterPluglet);
		eventBus.unregister(bookReader);
		eventBus.unregister(bookPreloader);
		overlayManager.remove(readingControls);
		mouseManager.unregisterMouseListener(readingControls);
		bookReader.shutDown();

		topLevelPanel.shutdown();

		if (textToSpeech != null) {
			textToSpeech.stopAll();
		}
		clientToolbar.removeNavigation(navButton);

		saveConfigs();

		log.info("NaturalSpeech plugin has shutDown");
	}

	@Subscribe
	private void onClientShutdown(ClientShutdown e) {
		// shutDown is not called on X button client exit, so we need to listen to clientShutdown
		saveConfigs();
	}

	private void saveConfigs() {
		voiceManager.saveVoiceConfig();
		textToSpeech.saveModelConfig();
		runtimeConfig.savePiperPath(runtimeConfig.getPiperPath());
		muteManager.saveConfig();
	}

	@Override
	public void resetConfiguration() {
		runtimeConfig.reset();
	}

	private void migrateLegacyConfigGroup() {
		final String legacyPrefix = LEGACY_CONFIG_GROUP + ".";
		List<String> legacyKeys = configManager.getConfigurationKeys(legacyPrefix);

		if (legacyKeys.isEmpty()) {
			return;
		}

		log.info("Migrating {} setting(s) from legacy config group '{}' to '{}'",
			legacyKeys.size(), LEGACY_CONFIG_GROUP, CONFIG_GROUP);

		for (String legacyKey : legacyKeys) {
			String key = legacyKey.substring(legacyPrefix.length());

			String value = configManager.getConfiguration(LEGACY_CONFIG_GROUP, key);
			log.debug("Migrating config key '{}' (value present: {})", key, value != null);
			if (value != null) {
				configManager.setConfiguration(CONFIG_GROUP, key, value);
			}

			configManager.unsetConfiguration(LEGACY_CONFIG_GROUP, key);
		}

		log.info("Legacy config migration complete");
	}
	//</editor-fold>

	//<editor-fold desc="> Hooks">

	@Subscribe
	private void onConfigChanged(ConfigChanged event) {
		if (!event.getGroup().equals(CONFIG_GROUP)) return;

		if (textToSpeech.isAnyEngineRunning()) {
			switch (event.getKey()) {
				case ConfigKeys.MUTE_SELF:
					log.trace("Detected mute-self toggle, clearing audio queue.");
					textToSpeech.clearPlayerAudioQueue(MagicUsernames.LOCAL_USER);
					break;

				case ConfigKeys.MUTE_OTHERS:
					log.trace("Detected mute-others toggle, clearing audio queue.");
					textToSpeech.clearOtherPlayersAudioQueue(MagicUsernames.LOCAL_USER);
					break;

			}
		}

		switch (event.getKey()) {
			case ConfigKeys.SHORTENED_PHRASES:
			case ConfigKeys.COMMON_ABBREVIATIONS:
				log.trace("Detected abbreviation changes, reloading into TextToSpeech");
				textToSpeech.loadShortenedPhrases();
				break;

			case ConfigKeys.NARRATOR_VOICE:
			case ConfigKeys.PERSONAL_VOICE:
			case ConfigKeys.GLOBAL_NPC_VOICE:
			case ConfigKeys.SYSTEM_VOICE:
			case ConfigKeys.TWITCH_VOICE:
			case ConfigKeys.CLAN_CHAT_VOICE:
			case ConfigKeys.FRIENDS_CHAT_VOICE:
				log.trace("Detected voice changes from config, loading in new voices");
				updateConfigVoice(event.getKey(), event.getNewValue());
				break;

			case ConfigKeys.ELEVENLABS_API_KEY:
				log.trace("Detected ElevenLabs API key change, reloading ElevenLabs");
				textToSpeech.reloadElevenLabs();
				break;

			case ConfigKeys.PIPER_SPEED:
				restartPiperOnceSpeedSettles();
				break;

			case ConfigKeys.SHOW_SIDEBAR_ICON:
				updateNavButton();
				break;
		}

	}

	private synchronized void restartPiperOnceSpeedSettles() {
		if (speedRestart != null) speedRestart.cancel(false);
		speedRestart = executor.schedule(() -> clientThread.invokeLater(textToSpeech::restartPiper),
			SPEED_SETTLE_MILLIS, TimeUnit.MILLISECONDS);
	}

	private void updateNavButton() {
		if (config.showSidebarIcon()) {
			clientToolbar.addNavigation(navButton);
		}
		else {
			clientToolbar.removeNavigation(navButton);
		}
	}


	private void updateConfigVoice(String configKey, String voiceString) {
		VoiceID voiceID;
		voiceID = VoiceID.fromIDString(voiceString);

		switch (configKey) {
			case ConfigKeys.NARRATOR_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.NARRATOR, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.NARRATOR, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.NARRATOR);
					voiceManager.resetForUsername(MagicUsernames.NARRATOR);
				}
				break;
			case ConfigKeys.PERSONAL_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.LOCAL_USER, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.LOCAL_USER, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.LOCAL_USER);
					voiceManager.resetForUsername(MagicUsernames.LOCAL_USER);
				}
				break;
			case ConfigKeys.GLOBAL_NPC_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.GLOBAL_NPC, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.GLOBAL_NPC, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.GLOBAL_NPC);
					voiceManager.resetForUsername(MagicUsernames.GLOBAL_NPC);
				}
				break;
			case ConfigKeys.SYSTEM_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.SYSTEM, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.SYSTEM, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.SYSTEM);
					voiceManager.resetForUsername(MagicUsernames.SYSTEM);
				}
				break;
			case ConfigKeys.TWITCH_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.TWITCH, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.TWITCH, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.TWITCH);
					voiceManager.resetForUsername(MagicUsernames.TWITCH);
				}
				break;
			case ConfigKeys.CLAN_CHAT_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.CLAN_CHAT, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.CLAN_CHAT, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.CLAN_CHAT);
					voiceManager.resetForUsername(MagicUsernames.CLAN_CHAT);
				}
				break;
			case ConfigKeys.FRIENDS_CHAT_VOICE:
				if (voiceID != null) {
					log.debug("Setting voice for {} to {}", MagicUsernames.FRIENDS_CHAT, voiceID);
					voiceManager.setDefaultVoiceIDForUsername(MagicUsernames.FRIENDS_CHAT, voiceID);
				}
				else {
					log.debug("Invalid voice for {}, resetting voices.", MagicUsernames.FRIENDS_CHAT);
					voiceManager.resetForUsername(MagicUsernames.FRIENDS_CHAT);
				}
				break;
		}
	}

	//</editor-fold>


	@Provides
	NaturalSpeechConfig provideConfig(ConfigManager configManager) {
		return configManager.getConfig(NaturalSpeechConfig.class);
	}
}
