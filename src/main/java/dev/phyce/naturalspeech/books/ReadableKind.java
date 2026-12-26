package dev.phyce.naturalspeech.books;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ReadableKind {
	BOOK("Books"),
	JOURNAL("Journals and diaries"),
	LETTER("Letters"),
	NOTE("Notes"),
	SCROLL("Scrolls"),
	RECIPE("Recipes"),
	POEM("Poems and songs"),
	DOCUMENT("Documents"),
	TABLET("Tablets"),
	SIGN("Signs and displays"),
	OTHER("Other");

	private final String label;
}
