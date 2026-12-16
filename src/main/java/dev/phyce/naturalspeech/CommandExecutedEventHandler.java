package dev.phyce.naturalspeech;

import com.google.inject.Inject;
import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import dev.phyce.naturalspeech.enums.LoggerLevel;
import dev.phyce.naturalspeech.helpers.PluginLoggerLevel;
import dev.phyce.naturalspeech.tts.MagicUsernames;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.events.CommandExecuted;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;

@Slf4j
public class CommandExecutedEventHandler {

	private final Client client;
	private final VoiceManager voiceManager;
	private final ConfigManager configManager;

	@Inject
	public CommandExecutedEventHandler(Client client, VoiceManager voiceManager, ConfigManager configManager) {
		this.client = client;
		this.voiceManager = voiceManager;
		this.configManager = configManager;
	}

	@Subscribe
	private void onCommandExecuted(CommandExecuted commandExecuted) {
		String[] args = commandExecuted.getArguments();

		//noinspection SwitchStatementWithTooFewBranches
		switch (commandExecuted.getCommand()) {
			case "nslogger": {
				String message;

				if (args.length < 1) {
					message = "Logger level is currently set to " + PluginLoggerLevel.current();
				}
				else {
					LoggerLevel newLoggerLevel = LoggerLevel.parse(args[0]);
					if (newLoggerLevel == null) {
						message = "Unknown logger level " + args[0] + ". Valid levels: " + LoggerLevel.names();
					}
					else {
						// Apply directly, then save it so the "Logging level" setting matches and persists.
						// The resulting ConfigChanged finds the level already applied and does nothing.
						PluginLoggerLevel.apply(newLoggerLevel);
						configManager.setConfiguration(CONFIG_GROUP, ConfigKeys.LOGGER_LEVEL, newLoggerLevel);
						message = "Logger level has been set to " + newLoggerLevel;
					}
				}

				client.addChatMessage(ChatMessageType.CONSOLE, "", message, null);
				break;
			}
			case "setvoice": {
				if (args.length < 2) {
					client.addChatMessage(ChatMessageType.CONSOLE, "",
						"use ::setvoice model:id username, for example ::setvoice libritts:2 Zezima", null);
				}
				else {
					VoiceID voiceId = VoiceID.fromIDString(args[0]);
					String username = Arrays.stream(args).skip(1).reduce((a, b) -> a + " " + b).orElse(args[1]);
					if (voiceId == null) {
						client.addChatMessage(ChatMessageType.CONSOLE, "", "voice id " + args[1] + " is invalid.",
							null);
					}
					else {
						voiceManager.setDefaultVoiceIDForUsername(username, voiceId);
						client.addChatMessage(ChatMessageType.CONSOLE, "", username + " voice is set to " + args[0],
							null);
					}
				}
				break;
			}
			case "unsetvoice": {
				if (args.length < 1) {
					client.addChatMessage(ChatMessageType.CONSOLE, "",
						"use ::unsetvoice username, for example ::unsetvoice Zezima", null);
				}
				else {
					String username = Arrays.stream(args).reduce((a, b) -> a + " " + b).orElse(args[0]);
					voiceManager.resetForUsername(username);
					client.addChatMessage(ChatMessageType.CONSOLE, "",
						"All voices are removed for " + username, null);
				}
				break;
			}
			case "checkvoice": {
				String username;
				if (args.length < 1) {
					//					client.addChatMessage(ChatMessageType.CONSOLE, "",
					//						"use ::checkvoice username, for example ::checkvoice Zezima", null);
					username = MagicUsernames.LOCAL_USER;
				}
				else {
					username = Arrays.stream(args).reduce((a, b) -> a + " " + b).orElse(args[0]);
				}

				List<VoiceID> voiceIds = voiceManager.checkVoiceIDWithUsername(username);
				if (voiceIds == null) {
					client.addChatMessage(ChatMessageType.CONSOLE, "",
						"There are no voices set for " + username + ".", null);
				}
				else {
					String idStr = voiceIds.stream().map(VoiceID::toString).reduce((a, b) -> a + ", " + b)
						.orElse("No voice set");
					client.addChatMessage(ChatMessageType.CONSOLE, "", username + " voice is set to " + idStr, null);
				}
				break;
			}
		}
	}


}
