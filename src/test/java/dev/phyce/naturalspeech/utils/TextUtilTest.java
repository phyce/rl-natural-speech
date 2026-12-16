package dev.phyce.naturalspeech.utils;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class TextUtilTest {

	@Test
	public void stripChatTags_removesColourTags() {
		assertEquals(
			"You no sword to hand over. Kovac give commission already. Go make me heavy spiked sword.",
			TextUtil.stripChatTags(
				"You no sword to hand over. Kovac give commission already. " +
					"Go make me <col=ef1020>heavy spiked</col> sword.")
		);
	}

	@Test
	public void stripChatTags_removesColourMacros() {
		assertEquals(
			"You no sword to hand over. Kovac give commission already. Go make me heavy spiked sword.",
			TextUtil.stripChatTags(
				"You no sword to hand over. Kovac give commission already. " +
					"Go make me @mes_hl_red@heavy spiked</col> sword.")
		);
		assertEquals(
			"You mix the digweed into the Mixalot, drastically improving its quality!",
			TextUtil.stripChatTags("You mix the digweed into the @mes_hl_pur@Mixalot</col>, drastically improving its quality!")
		);
		assertEquals(
			"You deposit some Mixalot, but fail to fulfil an order.",
			TextUtil.stripChatTags("You deposit some @mes_hl_pur@Mixalot</col>, but fail to fulfil an order.")
		);
		assertEquals(
			"Congratulations, you've completed an easy combat task: Into the Den of Giants.",
			TextUtil.stripChatTags("Congratulations, you've completed an easy combat task: @ach_comp@Into the Den of Giants</col>.")
		);
		assertEquals("You have been frozen!", TextUtil.stripChatTags("@mes_hl_red@You have been frozen!</col>"));
	}

	@Test
	public void stripChatTags_fillsInClanBroadcastVariables() {
		assertEquals(
			"PlatinaGuy has reached 115000000 XP in Ranged.",
			TextUtil.stripChatTags("<int_0=115000000>PlatinaGuy has reached <int_0:spacer> XP in Ranged.")
		);
		assertEquals(
			"Username has completed a quest: Dragon Slayer II",
			TextUtil.stripChatTags("<str_quest_name_0=Dragon Slayer II>Username has completed a quest: <str_quest_name_0>")
		);
	}

	@Test
	public void stripChatTags_fillsInReusedVariablesLeftToRight() {
		assertEquals(
			"Someone received a drop: 225 x Dragon bolts (unf) (560250 coins)",
			TextUtil.stripChatTags(
				"Someone received a drop: <int_0=225><int_0:spacer> x Dragon bolts (unf)<int_0=560250> (<int_0:spacer> coins)")
		);
	}

	@Test
	public void stripChatTags_fillsInSeveralVariables() {
		assertEquals(
			"5 x 1200 = 6000",
			TextUtil.stripChatTags("<int_0=5><long_0=1200><long_1=6000><int_0:spacer> x <long_0:spacer><br>= <long_1:spacer>")
		);
		assertEquals(
			"990 coins (1000 - 10)",
			TextUtil.stripChatTags(
				"<long_net=990><long_price=1000><long_tax=10><long_net:spacer> coins (<long_price:spacer> - <long_tax:spacer>)")
		);
		assertEquals("You have 5 charges.", TextUtil.stripChatTags("<int_0=5>You have <int_0> charges."));
	}

	@Test
	public void stripChatTags_unknownFormatGivesPlainDigits() {
		assertEquals(
			"Kills: 12 K/D Ratio: 25",
			TextUtil.stripChatTags("<int_0=12><int_kd=25>Kills: <int_0:spacer><br>K/D Ratio: <int_kd:spacer_1_z>")
		);
	}

	@Test
	public void stripChatTags_removesUndefinedVariables() {
		assertEquals("Value: .", TextUtil.stripChatTags("Value: <int_3:spacer>."));
	}

	@Test
	public void stripChatTags_removesTwitchColNormalPrefix() {
		assertEquals("hello from twitch", TextUtil.stripChatTags("<colNORMAL>hello from twitch"));
	}

	@Test
	public void stripChatTags_removesImageAndOtherTags() {
		assertEquals("nice drop", TextUtil.stripChatTags("<img=2>nice drop"));
		assertEquals("crossed out", TextUtil.stripChatTags("<str>crossed out</str>"));
	}

	@Test
	public void stripChatTags_keepsTypedAngleBrackets() {
		assertEquals("<3", TextUtil.stripChatTags("<lt>3"));
		assertEquals("<col=ff0000>", TextUtil.stripChatTags("<lt>col=ff0000<gt>"));
		assertEquals("<int_0=5>", TextUtil.stripChatTags("<lt>int_0=5<gt>"));
	}

	@Test
	public void stripChatTags_keepsTypedAngleBracketsWhileStrippingRealTags() {
		assertEquals("<3", TextUtil.stripChatTags("<col=ef1020><lt>3</col>"));
	}

	@Test
	public void stripChatTags_keepsTypedAtAndHyphen() {
		assertEquals("@@@", TextUtil.stripChatTags("<at><at><at>"));
		assertEquals("@mes_hl_red@", TextUtil.stripChatTags("<at>mes_hl_red<at>"));
		assertEquals("well-known", TextUtil.stripChatTags("well<nbh>known"));
	}

	@Test
	public void stripChatTags_turnsLineBreaksIntoSpaces() {
		assertEquals("a b", TextUtil.stripChatTags("a<br>b"));
		assertEquals("a b", TextUtil.stripChatTags("a<n>b"));
		assertEquals("well-known", TextUtil.stripChatTags("well-<br>known"));
		assertEquals("a b", TextUtil.stripChatTags(" a  <br> b "));
	}

	@Test
	public void stripChatTags_leavesPlainTextAlone() {
		assertEquals("just a normal message", TextUtil.stripChatTags("just a normal message"));
		assertEquals("", TextUtil.stripChatTags(""));
	}
}
