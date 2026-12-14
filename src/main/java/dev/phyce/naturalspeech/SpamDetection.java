package dev.phyce.naturalspeech;

import com.google.inject.Inject;
import dev.phyce.naturalspeech.spamdetection.ChatFilterPluglet;
import dev.phyce.naturalspeech.spamdetection.MessageFilter;
import dev.phyce.naturalspeech.spamdetection.SpamFilterPluglet;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class SpamDetection {

	private final ChatFilterPluglet chatFilterPluglet;
	private final SpamFilterPluglet spamFilterPluglet;
	private final MessageFilter messageFilter;

	@Inject
	private SpamDetection(ChatFilterPluglet chatFilterPluglet, SpamFilterPluglet spamFilterPluglet,
						  MessageFilter messageFilter
	) {
		this.chatFilterPluglet = chatFilterPluglet;
		this.spamFilterPluglet = spamFilterPluglet;
		this.messageFilter = messageFilter;

	}

	public boolean isSpam(String username, String text) {
		return spamFilterPluglet.isSpam(text) || chatFilterPluglet.isSpam(username, text);
	}

	public boolean containsMutedWord(String text) {
		return messageFilter.containsMutedWord(text);
	}

	public boolean isSystemMessageAllowed(String text) {
		return messageFilter.isSystemMessageAllowed(text);
	}


}
