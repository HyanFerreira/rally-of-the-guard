package net.hfstack.rallyguard.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.hfstack.rallyguard.api.command.GuardCommandScope;
import net.hfstack.rallyguard.config.RallyConfig;
import net.hfstack.rallyguard.network.NetworkConstants;
import net.hfstack.rallyguard.network.payload.GuardListS2CPayload;
import net.hfstack.rallyguard.network.payload.GuardSquadAssignmentC2SPayload;
import net.hfstack.rallyguard.network.payload.SquadDefinitionC2SPayload;
import net.hfstack.rallyguard.network.payload.SquadOfficerC2SPayload;
import net.hfstack.rallyguard.screen.SquadScreenModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class SquadManagementScreen extends Screen {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int MUTED = 0xFFAAAAAA;
    private static final int GOLD = 0xFFFFC94A;
    private static final int ERROR = 0xFFFF5555;
    private static final int SECTION = 0xFF777777;
    private static final int MAX_PANEL_WIDTH = 700;
    private static final int SCREEN_PAD = 12;
    private static final int PANEL_PADDING = ScreenLayout.LEDGER_PANEL_PADDING;
    private static final int NAVIGATION_GAP = 8;
    private static final int CONTENT_PADDING = GuiLayout.CONTENT_PADDING;
    private static final int BUTTON_HEIGHT = GuiLayout.BUTTON_HEIGHT;
    private static final int GAP = GuiLayout.CONTROL_GAP;
    private static final int BACK_BUTTON_WIDTH = 70;
    private static final int TRANSFER_BUTTON_WIDTH = 36;
    private static final int TRANSFER_GAP = TRANSFER_BUTTON_WIDTH + CONTENT_PADDING * 2;
    private static final int ROSTER_ROWS = 4;
    private static final int ROSTER_ROW_HEIGHT = 28;
    private static final int ROSTER_ROW_GAP = 2;
    private static final int PANEL_HEIGHT = ScreenLayout.LEDGER_PANEL_HEIGHT;
    private static final int SQUAD_TABS = 4;

    private GuardListS2CPayload snapshot;
    private final GuardCommandScope returnScope;
    private int selectedSquad;
    private int availablePage;
    private int memberPage;
    private UUID selectedAvailableGuard;
    private UUID selectedMemberGuard;
    private EditBox nameBox;
    private Component nameFeedback;

    public SquadManagementScreen(GuardListS2CPayload snapshot, GuardCommandScope returnScope) {
        super(Component.translatable("gui.rallyguard.squad.manage_title"));
        this.snapshot = snapshot;
        this.returnScope = returnScope;
    }

    void acceptSnapshot(GuardListS2CPayload updated) {
        if (!updated.squadsEnabled()) {
            Minecraft.getInstance().setScreen(new GuardCommandScreen(updated));
            return;
        }
        UUID selectedId = selected().map(GuardListS2CPayload.SquadEntry::id).orElse(null);
        snapshot = updated;
        selectedSquad = findSquadIndex(selectedId);
        clampSelection();
        retainValidSelections();
        clampPages();
        rebuildControls();
    }

    @Override
    protected void init() {
        super.init();
        rebuildControls();
    }

    private void rebuildControls() {
        clearWidgets();
        clampSelection();
        clampPages();
        int x = panelX();
        int panelW = panelWidth();
        ScreenLayout.TopBar topBar = topBar();
        List<ScreenLayout.HorizontalSpan> columns = columns();
        ScreenLayout.HorizontalSpan leftColumn = columns.getFirst();
        ScreenLayout.HorizontalSpan rightColumn = columns.getLast();
        int innerX = x + PANEL_PADDING;
        int innerRight = x + panelW - PANEL_PADDING;

        int renameW = 72;
        int newW = 52;
        int deleteW = 62;
        ScreenLayout.SquadTopControls topControls = ScreenLayout.squadTopControls(
                innerX, innerRight - innerX, BACK_BUTTON_WIDTH, renameW, newW, deleteW, GAP);
        addRenderableWidget(Button.builder(Component.translatable("gui.rallyguard.route.back"), button -> back())
                .bounds(topControls.back().x(), topBar.buttonsY(),
                        topControls.back().width(), BUTTON_HEIGHT).build());
        nameBox = new EditBox(font, topControls.name().x(), topBar.buttonsY(),
                topControls.name().width(), BUTTON_HEIGHT,
                Component.translatable("gui.rallyguard.squad.name"));
        nameBox.setMaxLength(48);
        selected().ifPresent(squad -> nameBox.setValue(squad.name()));
        nameBox.setResponder(value -> nameFeedback = null);
        addRenderableWidget(nameBox);

        Button rename = Button.builder(
                selected().isPresent()
                        ? Component.translatable("gui.rallyguard.squad.rename")
                        : Component.translatable("gui.rallyguard.squad.create"),
                button -> submitName()
        ).bounds(topControls.rename().x(), topBar.buttonsY(),
                topControls.rename().width(), BUTTON_HEIGHT).build();
        addRenderableWidget(rename);
        addRenderableWidget(Button.builder(Component.translatable("gui.rallyguard.squad.new"), button -> newSquad())
                .bounds(topControls.createNew().x(), topBar.buttonsY(),
                        topControls.createNew().width(), BUTTON_HEIGHT).build());
        Button delete = Button.builder(Component.translatable("gui.rallyguard.squad.delete"), button -> confirmDelete())
                .bounds(topControls.delete().x(), topBar.buttonsY(),
                        topControls.delete().width(), BUTTON_HEIGHT).build();
        delete.active = selected().isPresent();
        addRenderableWidget(delete);

        int squadTabsY = squadNavigationLayout().tabsY();
        ScreenLayout.SquadTabRow tabRow = ScreenLayout.squadTabRow(
                innerX, innerRight - innerX, GuiLayout.COMPACT_BUTTON_WIDTH, GAP);
        Button previousSquad = Button.builder(Component.literal("<"), button -> changeSquad(-1))
                .bounds(tabRow.previous().x(), squadTabsY,
                        tabRow.previous().width(), BUTTON_HEIGHT).build();
        previousSquad.active = !snapshot.squads().isEmpty() && selectedSquad > 0;
        addRenderableWidget(previousSquad);
        Button nextSquad = Button.builder(Component.literal(">"), button -> changeSquad(1))
                .bounds(tabRow.next().x(), squadTabsY,
                        tabRow.next().width(), BUTTON_HEIGHT).build();
        nextSquad.active = selectedSquad >= 0 && selectedSquad < snapshot.squads().size() - 1;
        addRenderableWidget(nextSquad);
        addSquadTabs(tabRow.tabs().x(), squadTabsY, tabRow.tabs().width());

        List<GuardListS2CPayload.Entry> available = availableGuards();
        List<GuardListS2CPayload.Entry> members = memberGuards();
        addGuardRows(available, availablePage, leftColumn, selectedAvailableGuard,
                guard -> {
                    selectedAvailableGuard = guard.guardId();
                    selectedMemberGuard = null;
                    rebuildControls();
                });
        addGuardRows(members, memberPage, rightColumn, selectedMemberGuard,
                guard -> {
                    selectedMemberGuard = guard.guardId();
                    selectedAvailableGuard = null;
                    rebuildControls();
                });

        ScreenLayout.VerticalSpan listCard = listCardVerticalSpan();
        int transferX = leftColumn.x() + leftColumn.width()
                + (TRANSFER_GAP - TRANSFER_BUTTON_WIDTH) / 2;
        int transferY = ScreenLayout.centeredBlockY(
                listCard.y() + 1, listCard.y() + listCard.height(), BUTTON_HEIGHT * 2 + GAP);
        Button assign = Button.builder(Component.literal("→"), button -> assignSelected())
                .bounds(transferX, transferY, TRANSFER_BUTTON_WIDTH, BUTTON_HEIGHT).build();
        assign.active = selected().isPresent() && selectedAvailable().isPresent();
        addRenderableWidget(assign);
        Button remove = Button.builder(Component.literal("←"), button -> removeSelected())
                .bounds(transferX, transferY + BUTTON_HEIGHT + GAP,
                        TRANSFER_BUTTON_WIDTH, BUTTON_HEIGHT).build();
        remove.active = selected().isPresent() && selectedMember().isPresent();
        addRenderableWidget(remove);

        ScreenLayout.VerticalSpan pager = pagerVerticalSpan();
        int leftPagerX = leftColumn.x() + CONTENT_PADDING;
        int rightPagerX = rightColumn.x() + CONTENT_PADDING;
        addRenderableWidget(Button.builder(Component.literal("<"), button -> changeAvailablePage(-1))
                .bounds(leftPagerX, pager.y(), GuiLayout.COMPACT_BUTTON_WIDTH, pager.height()).build());
        addRenderableWidget(Button.builder(Component.literal(">"), button -> changeAvailablePage(1))
                .bounds(leftPagerX + GuiLayout.COMPACT_BUTTON_WIDTH + GAP, pager.y(),
                        GuiLayout.COMPACT_BUTTON_WIDTH, pager.height()).build());
        addRenderableWidget(Button.builder(Component.literal("<"), button -> changeMemberPage(-1))
                .bounds(rightPagerX, pager.y(), GuiLayout.COMPACT_BUTTON_WIDTH, pager.height()).build());
        addRenderableWidget(Button.builder(Component.literal(">"), button -> changeMemberPage(1))
                .bounds(rightPagerX + GuiLayout.COMPACT_BUTTON_WIDTH + GAP, pager.y(),
                        GuiLayout.COMPACT_BUTTON_WIDTH, pager.height()).build());

        int officerX = rightColumn.x() + rightColumn.width() - CONTENT_PADDING - BACK_BUTTON_WIDTH;
        int actionY = compactControls() ? pager.y() - BUTTON_HEIGHT - GAP : pager.y();
        Button officer = Button.builder(Component.translatable(
                        selectedMember().filter(this::isOfficer).isPresent()
                                ? "gui.rallyguard.squad.clear_officer"
                                : "gui.rallyguard.squad.make_officer"),
                button -> toggleOfficer()).bounds(
                        officerX, actionY, BACK_BUTTON_WIDTH, BUTTON_HEIGHT).build();
        officer.active = selectedMember().filter(GuardListS2CPayload.Entry::captain).isPresent();
        addRenderableWidget(officer);
    }

    private void addSquadTabs(int tabsX, int tabsY, int availableWidth) {
        int count = Math.min(SQUAD_TABS, snapshot.squads().size());
        if (count == 0) return;
        int selectedExisting = Math.min(selectedSquad, snapshot.squads().size() - 1);
        int start = Math.max(0, Math.min(selectedExisting - count + 1, snapshot.squads().size() - count));
        List<ScreenLayout.HorizontalSpan> tabs =
                ScreenLayout.evenlySpacedHorizontalSpans(tabsX, availableWidth, count, GAP);
        for (int offset = 0; offset < count; offset++) {
            int index = start + offset;
            GuardListS2CPayload.SquadEntry squad = snapshot.squads().get(index);
            ScreenLayout.HorizontalSpan tabSpan = tabs.get(offset);
            Button tab = Button.builder(Component.literal(squad.name()), button -> selectSquad(index))
                    .bounds(tabSpan.x(), tabsY, tabSpan.width(), BUTTON_HEIGHT).build();
            tab.active = index != selectedSquad;
            addRenderableWidget(tab);
        }
    }

    private void addGuardRows(List<GuardListS2CPayload.Entry> guards, int page,
                              ScreenLayout.HorizontalSpan column,
                              UUID selectedGuard, java.util.function.Consumer<GuardListS2CPayload.Entry> onSelect) {
        int start = page * rowsPerPage();
        int end = Math.min(start + rowsPerPage(), guards.size());
        ScreenLayout.HorizontalSpan rowSpan = ScreenLayout.ledgerRosterSpan(column.x(), column.width(), 0);
        for (int i = start; i < end; i++) {
            GuardListS2CPayload.Entry guard = guards.get(i);
            int rowY = rowY(i - start);
            Button row = Button.builder(Component.empty(), button -> onSelect.accept(guard))
                    .bounds(rowSpan.x(), rowY, rowSpan.width(), ROSTER_ROW_HEIGHT).build();
            addRenderableWidget(row);
        }
    }

    private void submitName() {
        int maximumNameLength = RallyConfig.maxSquadNameLength();
        SquadScreenModel.NameValidation validation =
                SquadScreenModel.validateName(nameBox.getValue(), maximumNameLength);
        if (validation == SquadScreenModel.NameValidation.EMPTY) {
            nameFeedback = Component.translatable("gui.rallyguard.squad.invalid_name");
            return;
        }
        if (validation == SquadScreenModel.NameValidation.TOO_LONG) {
            nameFeedback = Component.translatable(
                    "gui.rallyguard.squad.name_too_long", maximumNameLength);
            return;
        }
        nameFeedback = null;
        Optional<GuardListS2CPayload.SquadEntry> squad = selected();
        ClientPlayNetworking.send(new SquadDefinitionC2SPayload(
                squad.isPresent() ? NetworkConstants.SQUAD_RENAME : NetworkConstants.SQUAD_CREATE,
                squad.map(GuardListS2CPayload.SquadEntry::id), nameBox.getValue()
        ));
    }

    private void newSquad() {
        nameFeedback = null;
        selectedSquad = snapshot.squads().size();
        selectedAvailableGuard = null;
        selectedMemberGuard = null;
        availablePage = 0;
        memberPage = 0;
        rebuildControls();
        nameBox.setValue("");
        setInitialFocus(nameBox);
    }

    private void confirmDelete() {
        selected().ifPresent(squad -> Minecraft.getInstance().setScreen(new ConfirmScreen(
                confirmed -> {
                    if (confirmed) ClientPlayNetworking.send(new SquadDefinitionC2SPayload(
                            NetworkConstants.SQUAD_DELETE, Optional.of(squad.id()), ""
                    ));
                    Minecraft.getInstance().setScreen(this);
                },
                Component.translatable("gui.rallyguard.squad.delete_confirm_title"),
                Component.translatable("gui.rallyguard.squad.delete_confirm", squad.name())
        )));
    }

    private void assignSelected() {
        Optional<GuardListS2CPayload.Entry> guard = selectedAvailable();
        Optional<GuardListS2CPayload.SquadEntry> squad = selected();
        if (guard.isEmpty() || squad.isEmpty()) return;
        GuardListS2CPayload.Entry entry = guard.get();
        if (entry.squadId().isPresent()) {
            String previous = squadName(entry.squadId()).orElse(Component.translatable("gui.rallyguard.squad.scope_unassigned").getString());
            Minecraft.getInstance().setScreen(new ConfirmScreen(
                    confirmed -> {
                        if (confirmed) sendAssignment(entry.entityId(), Optional.of(squad.get().id()));
                        Minecraft.getInstance().setScreen(this);
                    },
                    Component.translatable("gui.rallyguard.squad.move_confirm_title"),
                    Component.translatable("gui.rallyguard.squad.move_confirm", entry.name(), previous, squad.get().name())
            ));
            return;
        }
        sendAssignment(entry.entityId(), Optional.of(squad.get().id()));
    }

    private void removeSelected() {
        selectedMember().ifPresent(guard -> sendAssignment(guard.entityId(), Optional.empty()));
    }

    private void sendAssignment(int entityId, Optional<UUID> squadId) {
        ClientPlayNetworking.send(new GuardSquadAssignmentC2SPayload(entityId, squadId));
    }

    private void toggleOfficer() {
        Optional<GuardListS2CPayload.Entry> guard = selectedMember();
        selected().ifPresent(squad -> guard.ifPresent(entry -> ClientPlayNetworking.send(new SquadOfficerC2SPayload(
                squad.id(), isOfficer(entry) ? -1 : entry.entityId()
        ))));
    }

    private void changeSquad(int delta) {
        if (snapshot.squads().isEmpty()) return;
        selectedSquad = Math.max(0, Math.min(
                Math.min(selectedSquad, snapshot.squads().size() - 1) + delta,
                snapshot.squads().size() - 1
        ));
        resetSquadSelection();
        rebuildControls();
    }

    private void selectSquad(int index) {
        selectedSquad = Math.max(0, Math.min(index, snapshot.squads().size() - 1));
        resetSquadSelection();
        rebuildControls();
    }

    private void resetSquadSelection() {
        selectedAvailableGuard = null;
        selectedMemberGuard = null;
        availablePage = 0;
        memberPage = 0;
    }

    private void changeAvailablePage(int delta) {
        availablePage = cyclePage(availablePage, delta, availableGuards().size());
        selectedAvailableGuard = null;
        rebuildControls();
    }

    private void changeMemberPage(int delta) {
        memberPage = cyclePage(memberPage, delta, memberGuards().size());
        selectedMemberGuard = null;
        rebuildControls();
    }

    private int cyclePage(int page, int delta, int entries) {
        int pages = Math.max(1, (entries + rowsPerPage() - 1) / rowsPerPage());
        return Math.floorMod(page + delta, pages);
    }

    private List<GuardListS2CPayload.Entry> availableGuards() {
        return selected().map(squad -> new SquadScreenModel(snapshot, returnScope).outside(squad.id()))
                .orElse(snapshot.entries());
    }

    private List<GuardListS2CPayload.Entry> memberGuards() {
        return selected().map(squad -> new SquadScreenModel(snapshot, returnScope).members(squad.id()))
                .orElse(List.of());
    }

    private Optional<GuardListS2CPayload.Entry> selectedAvailable() {
        return findGuard(availableGuards(), selectedAvailableGuard);
    }

    private Optional<GuardListS2CPayload.Entry> selectedMember() {
        return findGuard(memberGuards(), selectedMemberGuard);
    }

    private Optional<GuardListS2CPayload.Entry> findGuard(List<GuardListS2CPayload.Entry> guards, UUID id) {
        if (id == null) return Optional.empty();
        return guards.stream().filter(guard -> guard.guardId().equals(id)).findFirst();
    }

    private Optional<String> squadName(Optional<UUID> squadId) {
        return new SquadScreenModel(snapshot, returnScope).squadName(squadId);
    }

    private boolean isOfficer(GuardListS2CPayload.Entry guard) {
        return selected().flatMap(GuardListS2CPayload.SquadEntry::officerGuardId)
                .filter(guard.guardId()::equals).isPresent();
    }

    private Optional<GuardListS2CPayload.SquadEntry> selected() {
        return selectedSquad >= 0 && selectedSquad < snapshot.squads().size()
                ? Optional.of(snapshot.squads().get(selectedSquad)) : Optional.empty();
    }

    private int findSquadIndex(UUID squadId) {
        if (squadId == null) return Math.min(selectedSquad, snapshot.squads().size());
        for (int i = 0; i < snapshot.squads().size(); i++) {
            if (snapshot.squads().get(i).id().equals(squadId)) return i;
        }
        return 0;
    }

    private void clampSelection() {
        selectedSquad = Math.max(0, Math.min(selectedSquad, snapshot.squads().size()));
    }

    private void clampPages() {
        availablePage = Math.min(availablePage, Math.max(0, (availableGuards().size() - 1) / rowsPerPage()));
        memberPage = Math.min(memberPage, Math.max(0, (memberGuards().size() - 1) / rowsPerPage()));
    }

    private void retainValidSelections() {
        if (selectedAvailable().isEmpty()) selectedAvailableGuard = null;
        if (selectedMember().isEmpty()) selectedMemberGuard = null;
    }

    private void back() {
        Minecraft.getInstance().setScreen(new GuardCommandScreen(snapshot, returnScope));
    }

    @Override
    public void onClose() {
        back();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        int x = panelX();
        int y = panelY();
        int panelW = panelWidth();
        List<ScreenLayout.HorizontalSpan> columns = columns();
        ScreenLayout.HorizontalSpan leftColumn = columns.getFirst();
        ScreenLayout.HorizontalSpan rightColumn = columns.getLast();
        ScreenLayout.TopBar topBar = topBar();
        int contentTop = contentTop();
        int contentBottom = topBar.contentBottomY();
        ScreenLayout.SectionHeader header = ScreenLayout.ledgerSectionHeader(
                contentTop, font.lineHeight, compactLayout());
        ScreenLayout.VerticalSpan listCardVertical = listCardVerticalSpan();
        ScreenLayout.HorizontalSpan leftListCard =
                ScreenLayout.ledgerRosterCardSpan(leftColumn.x(), leftColumn.width(), 0);
        ScreenLayout.HorizontalSpan rightListCard =
                ScreenLayout.ledgerRosterCardSpan(rightColumn.x(), rightColumn.width(), 0);
        graphics.fill(x, y, x + panelW, y + panelHeight(), 0xF0101010);
        graphics.outline(x, y, panelW, panelHeight(), WHITE);
        graphics.centeredText(font, title, width / 2, topBar.titleY(), WHITE);
        if (nameFeedback != null) {
            String feedback = trimToWidth(nameFeedback.getString(), panelW - PANEL_PADDING * 2);
            graphics.centeredText(font, Component.literal(feedback), width / 2,
                    topBar.titleY() + font.lineHeight + 2, ERROR);
        }
        graphics.outline(leftColumn.x(), contentTop, leftColumn.width(), contentBottom - contentTop, SECTION);
        graphics.outline(rightColumn.x(), contentTop, rightColumn.width(), contentBottom - contentTop, SECTION);
        graphics.outline(leftListCard.x(), listCardVertical.y(),
                leftListCard.width(), listCardVertical.height(), SECTION);
        graphics.outline(rightListCard.x(), listCardVertical.y(),
                rightListCard.width(), listCardVertical.height(), SECTION);

        String selectedName = selected().map(GuardListS2CPayload.SquadEntry::name)
                .orElseGet(() -> Component.translatable("gui.rallyguard.squad.new").getString());
        graphics.text(font, Component.translatable("gui.rallyguard.squad.available"),
                leftColumn.x() + CONTENT_PADDING, header.titleY(), WHITE);
        graphics.text(font, Component.translatable("gui.rallyguard.squad.members", selectedName),
                rightColumn.x() + CONTENT_PADDING, header.titleY(), WHITE);

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        drawGuardRows(graphics, availableGuards(), availablePage, leftColumn, selectedAvailableGuard, true);
        drawGuardRows(graphics, memberGuards(), memberPage, rightColumn, selectedMemberGuard, false);
        int pagesAvailable = pageCount(availableGuards().size());
        int pagesMembers = pageCount(memberGuards().size());
        ScreenLayout.VerticalSpan pager = pagerVerticalSpan();
        int pageLabelOffset = (GuiLayout.COMPACT_BUTTON_WIDTH + GAP) * 2 + CONTENT_PADDING;
        graphics.text(font, Component.literal((availablePage + 1) + " / " + pagesAvailable),
                leftColumn.x() + CONTENT_PADDING + pageLabelOffset,
                ScreenLayout.centeredLineY(pager.y(), pager.height(), font.lineHeight), MUTED);
        graphics.text(font, Component.literal((memberPage + 1) + " / " + pagesMembers),
                rightColumn.x() + CONTENT_PADDING + pageLabelOffset,
                ScreenLayout.centeredLineY(pager.y(), pager.height(), font.lineHeight), MUTED);
    }

    private void drawGuardRows(GuiGraphicsExtractor graphics, List<GuardListS2CPayload.Entry> guards, int page,
                               ScreenLayout.HorizontalSpan column,
                               UUID selectedGuard, boolean showSquad) {
        int start = page * rowsPerPage();
        int end = Math.min(start + rowsPerPage(), guards.size());
        ScreenLayout.HorizontalSpan rowSpan = ScreenLayout.ledgerRosterSpan(column.x(), column.width(), 0);
        for (int i = start; i < end; i++) {
            GuardListS2CPayload.Entry guard = guards.get(i);
            int rowY = rowY(i - start);
            ScreenLayout.TextLines textLines = ScreenLayout.rosterRowTextLines(
                    rowY, ROSTER_ROW_HEIGHT, font.lineHeight, 2);
            int color = guard.guardId().equals(selectedGuard) ? GOLD : WHITE;
            String captain = guard.captain()
                    ? " · " + Component.translatable("gui.rallyguard.muster.captain").getString() : "";
            graphics.text(font, Component.literal(trimToWidth(
                            guard.name() + captain, rowSpan.width() - CONTENT_PADDING * 2)),
                    rowSpan.x() + CONTENT_PADDING, textLines.firstY(), color);
            String squad = showSquad
                    ? squadName(guard.squadId()).orElse(Component.translatable("gui.rallyguard.squad.scope_unassigned").getString())
                    : Component.translatable("gui.rallyguard.squad.member").getString();
            String detail = GuardSummaryText.rosterDetail(
                    guard.level(), guard.rank(), Component.literal(squad)
            ).getString();
            graphics.text(font, Component.literal(trimToWidth(
                            detail, rowSpan.width() - CONTENT_PADDING * 2)),
                    rowSpan.x() + CONTENT_PADDING, textLines.secondY(), MUTED);
        }
    }

    private String trimToWidth(String text, int maxWidth) {
        return font.plainSubstrByWidth(text, Math.max(8, maxWidth));
    }

    private int panelWidth() {
        return Math.min(MAX_PANEL_WIDTH, Math.max(420, width - SCREEN_PAD * 2));
    }

    private List<ScreenLayout.HorizontalSpan> columns() {
        return ScreenLayout.equalColumnSpans(
                panelX(), panelWidth(), PANEL_PADDING, TRANSFER_GAP);
    }

    private int panelX() {
        return (width - panelWidth()) / 2;
    }

    private int panelY() {
        return (height - panelHeight()) / 2;
    }

    private int panelHeight() {
        return Math.min(PANEL_HEIGHT, Math.max(220, height - SCREEN_PAD));
    }

    private boolean compactLayout() {
        return panelHeight() < PANEL_HEIGHT || panelWidth() < 600;
    }

    private int rowsPerPage() {
        return ScreenLayout.ledgerRosterPageSize(listCardVerticalSpan().height());
    }

    private int pageCount(int entries) {
        return Math.max(1, (entries + rowsPerPage() - 1) / rowsPerPage());
    }

    private boolean compactControls() {
        return panelWidth() < 600;
    }

    private ScreenLayout.TopBar topBar() {
        return ScreenLayout.ledgerTopBar(
                panelY(), panelHeight(), font.lineHeight - 1, BUTTON_HEIGHT, PANEL_PADDING);
    }

    private int contentTop() {
        return squadNavigationLayout().contentY();
    }

    private ScreenLayout.SquadNavigationLayout squadNavigationLayout() {
        return ScreenLayout.squadNavigationLayout(
                topBar().buttonsY(), BUTTON_HEIGHT, NAVIGATION_GAP);
    }

    private ScreenLayout.VerticalSpan pagerVerticalSpan() {
        return ScreenLayout.ledgerPagerVerticalSpan(
                topBar().contentBottomY(), BUTTON_HEIGHT, CONTENT_PADDING);
    }

    private ScreenLayout.VerticalSpan listCardVerticalSpan() {
        return ScreenLayout.squadListCardVerticalSpan(
                contentTop(), topBar().contentBottomY(), font.lineHeight,
                compactLayout(), compactControls(), CONTENT_PADDING, BUTTON_HEIGHT, GAP);
    }

    private int rowY(int rowIndex) {
        ScreenLayout.VerticalSpan card = listCardVerticalSpan();
        int rowsTop = compactControls()
                ? card.y() + Math.max(2, CONTENT_PADDING / 5)
                : ScreenLayout.centeredRowsTop(
                        card.y(), card.height(), rowsPerPage(),
                        ROSTER_ROW_HEIGHT, ROSTER_ROW_GAP);
        return rowsTop
                + Math.max(0, rowIndex) * (ROSTER_ROW_HEIGHT + ROSTER_ROW_GAP);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
