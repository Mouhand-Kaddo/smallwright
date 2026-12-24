package dev.smallwright.controller.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import kotlin.Unit;
import org.junit.Test;

public final class AppsAndChatsTest {
    private static final long MINUTE = 60_000;
    private static final long HOUR = 60 * MINUTE;
    private static final long DAY = 24 * HOUR;
    private static final long NOW = 1_000 * DAY;

    private static AppRow row(String name, AppRowState state, long changedAt) {
        return new AppRow("id-" + name, name, "First version", state, changedAt, null, false);
    }

    private static UiState apps(AppRow... rows) {
        UiState ui = new UiState();
        List<String> names = new ArrayList<>();
        for (AppRow row : rows) names.add(row.getName());
        ui.getProjectPicker().setItems(names);
        ui.getProjectPicker().setSelection(0);
        ui.setApps(List.of(rows));
        ui.setAppsOpen(true);
        return ui;
    }

    private static List<Integer> recordPicks(Picker picker) {
        List<Integer> picked = new ArrayList<>();
        picker.setOnSelect(
                position -> {
                    picked.add(position);
                    return Unit.INSTANCE;
                });
        return picked;
    }

    private static String word(AppRow row, LiveRun live) {
        return AppsKt.appState(row, live, NOW).getFirst();
    }

    private static LiveRun live(StepKind kind, String text) {
        return new LiveRun("chat", null, List.of(new Step(kind, text)));
    }

    @Test
    public void theAppWorkedOnLastComesFirstAndKeepsItsPlaceInThePicker() {
        UiState ui =
                apps(
                        row("Counter", AppRowState.IDLE, NOW - DAY),
                        row("Notes", AppRowState.INSTALL, NOW),
                        row("Timer", AppRowState.IDLE, NOW - HOUR));

        List<Integer> places = new ArrayList<>();
        for (AppLine line : AppsKt.appLines(ui)) places.add(line.getPosition());

        assertEquals(List.of(1, 2, 0), places);
    }

    @Test
    public void anUntouchedNewAppIsListedOnlyWhileItHoldsADraft() {
        AppRow untouched =
                new AppRow("id-new", "New app", "App ideas", AppRowState.IDLE, NOW, null, true);
        UiState ui = apps(untouched, row("Notes", AppRowState.IDLE, NOW - HOUR));

        assertEquals(1, AppsKt.appLines(ui).size());
        assertEquals(1, AppsKt.appLines(ui).get(0).getPosition());

        ui.getModelRequest().setText("A tea timer");
        assertEquals(2, AppsKt.appLines(ui).size());

        ui.getProjectPicker().setSelection(1);
        assertEquals(1, AppsKt.appLines(ui).size());
    }

    @Test
    public void rowsReadBeforeTheAppsChangedAreNotShownForOtherApps() {
        UiState ui = apps(row("Counter", AppRowState.IDLE, NOW), row("Notes", AppRowState.IDLE, 1));

        ui.getProjectPicker().setItems(List.of("Counter", "Timer"));
        assertEquals(List.of(), AppsKt.appLines(ui));

        ui.getProjectPicker().setItems(List.of("Counter", "Notes", "Timer"));
        assertEquals(List.of(), AppsKt.appLines(ui));
    }

    @Test
    public void anAppSaysWhatItWaitsForOrHowLongAgoItChanged() {
        assertEquals("Install", word(row("A", AppRowState.INSTALL, NOW - 9 * DAY), null));
        assertEquals("Installed", word(row("A", AppRowState.INSTALLED, NOW - HOUR), null));
        assertEquals("2 d", word(row("A", AppRowState.INSTALLED, NOW - 2 * DAY), null));
        assertEquals("5 min", word(row("A", AppRowState.IDLE, NOW - 5 * MINUTE), null));
    }

    @Test
    public void aRunningAppSaysBuildingOnlyWhileThePhoneBuildsIt() {
        AppRow running = row("A", AppRowState.WORKING, NOW);

        assertEquals("Working", word(running, null));
        assertEquals("Working", word(running, live(StepKind.THINKING, "Thinking")));
        assertEquals("Building", word(running, live(StepKind.RUNNING, "Building on this phone")));
        assertEquals("Asking", word(running, live(StepKind.ASKING, "Add the library x?")));
    }

    @Test
    public void anAgeIsShortAndNeverNegative() {
        assertEquals("now", AppsKt.age(NOW + HOUR, NOW));
        assertEquals("now", AppsKt.age(NOW - MINUTE + 1, NOW));
        assertEquals("1 min", AppsKt.age(NOW - MINUTE, NOW));
        assertEquals("23 h", AppsKt.age(NOW - DAY + 1, NOW));
        assertEquals("364 d", AppsKt.age(NOW - 364 * DAY, NOW));
        assertEquals("1 y", AppsKt.age(NOW - 365 * DAY, NOW));
    }

    @Test
    public void theLetterOfAnAppIsOneWholeCharacter() {
        assertEquals("W", AppsKt.firstLetter(" water tracker"));
        assertEquals("\uD83D\uDCDA", AppsKt.firstLetter("\uD83D\uDCDA Reading list"));
        assertEquals("\u0645", AppsKt.firstLetter("\u0645\u062A\u062A\u0628\u0639"));
        assertEquals("", AppsKt.firstLetter("  "));
    }

    @Test
    public void theOpenAppOpensWithoutBeingPickedAgain() {
        UiState ui = apps(row("Counter", AppRowState.IDLE, NOW), row("Notes", AppRowState.IDLE, 1));
        ui.getProjectPicker().setEnabled(false);
        List<Integer> picked = recordPicks(ui.getProjectPicker());

        assertTrue(AppsKt.openApp(ui, 0));

        assertFalse(ui.getAppsOpen());
        assertEquals(List.of(), picked);
    }

    @Test
    public void aSecondTapOnTheListOpensNothingMore() {
        UiState ui =
                apps(
                        row("Counter", AppRowState.IDLE, NOW),
                        row("Notes", AppRowState.IDLE, 1),
                        row("Timer", AppRowState.IDLE, 2));
        List<Integer> picked = recordPicks(ui.getProjectPicker());

        assertTrue(AppsKt.openApp(ui, 1));
        assertFalse(AppsKt.openApp(ui, 2));

        assertEquals(List.of(1), picked);
    }

    @Test
    public void theListStaysWhenTheBuilderRefusesToLeaveTheOpenApp() {
        UiState ui = apps(row("Counter", AppRowState.IDLE, NOW), row("Notes", AppRowState.IDLE, 1));
        ui.getProjectPicker()
                .setOnSelect(
                        position -> {
                            ui.getProjectPicker().setSelection(0);
                            return Unit.INSTANCE;
                        });

        assertFalse(AppsKt.openApp(ui, 1));
        assertTrue(ui.getAppsOpen());

        ui.getProjectPicker().setEnabled(false);
        assertFalse(AppsKt.openApp(ui, 1));
        assertTrue(ui.getAppsOpen());
    }

    @Test
    public void aDoubleTapOnNewChatMakesOneChatAndClosesTheChats() {
        UiState ui = new UiState();
        ui.setChatsOpen(true);
        int[] made = {0};
        ui.getNewChat().setOnClickListener(() -> made[0]++);

        ChatSwitcherKt.runFromChats(ui, ui.getNewChat());
        ChatSwitcherKt.runFromChats(ui, ui.getNewChat());

        assertEquals(1, made[0]);
        assertFalse(ui.getChatsOpen());
    }

    @Test
    public void aSecondTapWhileTheChatsClosePicksNothing() {
        UiState ui = new UiState();
        ui.setChatsOpen(true);
        ui.getChatPicker().setItems(List.of("App ideas", "Bigger buttons", "Colours"));
        List<Integer> picked = recordPicks(ui.getChatPicker());

        assertTrue(ChatSwitcherKt.pickChat(ui, 1));
        assertFalse(ChatSwitcherKt.pickChat(ui, 2));

        assertEquals(List.of(1), picked);
        assertEquals(1, ui.getChatPicker().getSelectedItemPosition());
    }

    @Test
    public void theChatHidesOnlyTheMessagesThatSayAllIsWell() {
        assertTrue(ControllerScreenKt.isRoutine("Project: Notes. Source revision 3 ready."));
        assertTrue(
                ControllerScreenKt.isRoutine(
                        "Project: Notes. Source revision 3; connecting to compiler."));
        assertTrue(ControllerScreenKt.isRoutine("Opening saved project and checking recovery..."));
        assertTrue(ControllerScreenKt.isRoutine(Labels.READY_TO_BUILD));
        assertFalse(ControllerScreenKt.isRoutine("Project changed while switching. Review it."));
        assertFalse(ControllerScreenKt.isRoutine("Type a message first."));
    }

    @Test
    public void undoStandsBesideInstallUntilThePersonSaysMore() {
        UiState ui = new UiState();
        ui.getInstall().setEnabled(true);
        ui.getUndo().setEnabled(true);
        ui.setTranscript(
                List.of(
                        new Turn("user", 1, "Build it"),
                        new Turn("assistant", 2, "Done."),
                        new Turn("status", 2, "Your app is ready.")));
        ui.setUndoUnder(1);
        assertTrue(ChatKt.undoBeside(ui));

        ui.getAcceptTest().setEnabled(true);
        assertFalse(ChatKt.undoBeside(ui));

        ui.getAcceptTest().setEnabled(false);
        List<Turn> more = new ArrayList<>(ui.getTranscript());
        more.add(new Turn("user", 2, "What does it do?"));
        ui.setTranscript(more);
        assertFalse(ChatKt.undoBeside(ui));
    }

    @Test
    public void anEmptyChatOffersABuiltAppUntilItIsKept() {
        UiState ui = new UiState();
        assertTrue(ControllerScreenKt.nothingSaid(ui));
        assertFalse(ChatKt.awaitsInstallOrTest(ui));

        ui.getInstall().setEnabled(true);
        assertTrue(ChatKt.awaitsInstallOrTest(ui));
        assertSame(ui.getInstall(), ChatKt.primaryAction(ui));

        ui.getOpenApp().setEnabled(true);
        ui.getAcceptTest().setEnabled(true);
        assertTrue(ChatKt.awaitsInstallOrTest(ui));

        ui.getAcceptTest().setEnabled(false);
        assertFalse(ChatKt.awaitsInstallOrTest(ui));
    }

    @Test
    public void installStaysOnProjectToolsBecauseAnInstalledUntestedAppShowsItWorksInstead() {
        UiState ui = new UiState();
        ui.getInstall().setEnabled(true);
        ui.getAcceptTest().setEnabled(true);

        assertSame(ui.getAcceptTest(), ChatKt.primaryAction(ui));
        assertTrue(ControllerScreenKt.projectTools(ui).contains(ui.getInstall()));
    }

    @Test
    public void afterAnUndoWithNoBuildOfThoseFilesBuildingIsTheNextStep() {
        UiState ui = new UiState();
        ui.getBuild().setEnabled(true);
        assertNull(ChatKt.primaryAction(ui));

        ui.getBuild().setText(Labels.BUILD_APP);

        assertSame(ui.getBuild(), ChatKt.primaryAction(ui));
        assertTrue(ControllerScreenKt.projectTools(ui).contains(ui.getUndo()));
    }
}
