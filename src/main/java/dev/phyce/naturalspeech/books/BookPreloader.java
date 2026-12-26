package dev.phyce.naturalspeech.books;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.exceptions.VoiceSelectionOutOfOption;
import dev.phyce.naturalspeech.tts.AudioFolder;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceID;
import dev.phyce.naturalspeech.tts.VoiceManager;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Item;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.eventbus.Subscribe;

@Singleton
public class BookPreloader {
	private final NaturalSpeechConfig config;
	private final BookCatalog catalog;
	private final VoiceManager voiceManager;
	private final TextToSpeech textToSpeech;
	private final BookLibrary library;
	private final LibraryAudio libraryAudio;
	private final Set<String> preloaded = new HashSet<>();

	@Inject
	public BookPreloader(NaturalSpeechConfig config, BookCatalog catalog, VoiceManager voiceManager, TextToSpeech textToSpeech,
						 BookLibrary library, LibraryAudio libraryAudio) {
		this.config = config;
		this.catalog = catalog;
		this.voiceManager = voiceManager;
		this.textToSpeech = textToSpeech;
		this.library = library;
		this.libraryAudio = libraryAudio;
	}

	@Subscribe
	private void onItemContainerChanged(ItemContainerChanged event) {
		if (event.getContainerId() != InventoryID.INV || !config.readBooksAloud()) return;

		VoiceID voiceID;
		try {
			voiceID = voiceManager.getNarratorVoiceID();
		} catch (VoiceSelectionOutOfOption e) {
			return;
		}

		for (Item item : event.getItemContainer().getItems()) {
			BookCatalog.CatalogMatch book = catalog.findByItem(item.getId());
			if (book == null || !library.keepsBook(book.getTitle())) continue;

			String key = voiceID + "|" + book.getTitle();
			if (preloaded.contains(key)) continue;

			List<String> pieces = BookReader.piecesOf(book.getPages().firstEntry().getValue(), voiceID);
			AudioFolder bookAudio = libraryAudio.folderFor(book.getTitle());
			if (pieces.isEmpty() || bookAudio == null) continue;

			if (textToSpeech.preload(voiceID, pieces.get(0), bookAudio)) preloaded.add(key);
		}
	}
}
