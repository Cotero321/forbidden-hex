package com.example.akaishi.forbidden.forge.familiar;

import com.example.akaishi.forbidden.familiar.FamiliarBehaviorService;
import com.example.akaishi.forbidden.familiar.FamiliarBond;
import com.example.akaishi.forbidden.familiar.FamiliarTemplateSkillService;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookLoadout;
import com.example.akaishi.forbidden.familiar.core.FamiliarBookSkill;
import com.example.akaishi.forbidden.familiar.core.FamiliarData;
import com.example.akaishi.forbidden.familiar.core.FamiliarMode;
import com.example.akaishi.forbidden.familiar.core.FamiliarTemplateId;
import com.example.akaishi.forbidden.familiar.entity.FamiliarEntity;
import com.example.akaishi.forbidden.familiar.info.FamiliarInfoMenu;
import com.example.akaishi.forbidden.familiar.info.FamiliarNameNetwork;
import com.example.akaishi.forbidden.familiar.info.FamiliarProfileStat;
import com.example.akaishi.forbidden.visual.api.client.gui.GuiPrimitives;
import com.example.akaishi.forbidden.soul.SoulAffinity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** The owner's dossier for a summoned familiar. */
public final class FamiliarInfoScreen extends AbstractContainerScreen<FamiliarInfoMenu> {
    private static final String LANG = "gui.forbidden_hex.familiar_info.";
    private static final int GOLD = 0xFFEDC890;
    private static final int TEXT = 0xFFF2E6D6;
    private static final int MUTED = 0xFFC9B1AA;
    private static final int RIM = 0xFF78504C;
    private static final int DIVIDER = 0xFF54373A;
    private static final int CARD = 0xFF251B20;
    private static final int SKILL_INSET = 0xFF1C151B;
    private static final int SOURCE_FILL = 0xFF73B7BA;
    private static final FamiliarProfileStat[] STATS = FamiliarProfileStat.values();
    private final ModeButton[] modeButtons = new ModeButton[FamiliarMode.values().length];
    private static final FamiliarBookSkill[] BOOKS = FamiliarBookSkill.values();
    private final PanelButton[] bookSlots = new PanelButton[FamiliarBookLoadout.SLOT_COUNT];
    private int selectedBook;
    private int selectedSlot;
    private List<net.minecraft.world.item.crafting.CraftingRecipe> supplyRecipes = List.of();
    private int selectedRecipe;
    private PanelButton recipeButton;
    private int bookGroup = -1, bookFilter;
    private PanelButton groupButton, filterButton, orderButton;
    private static final String[] FILTERS = {"all", "eligible", "learned", "craft", "find"};
    private PanelButton booksTab, previousBook, nextBook, bookAction;
    private EditBox nameInput;
    private PanelButton saveName;
    private PanelButton overviewTab;
    private PanelButton statsTab;
    private PanelButton skillsTab;
    private final PanelButton[] skillTabs = new PanelButton[SkillSection.values().length];
    private Page page = Page.OVERVIEW;
    private SkillSection skillSection = SkillSection.TEMPLATE;

    private enum Page { OVERVIEW, STATS, SKILLS, BOOKS }
    private enum SkillSection { TEMPLATE, PRIMARY, SECONDARY }
    private String seenName;

    public FamiliarInfoScreen(FamiliarInfoMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 248;
        imageHeight = 234;
        inventoryLabelX = 12;
        inventoryLabelY = 140;
    }

    @Override protected void init() {
        String draft = nameInput == null ? null : nameInput.getValue();
        super.init();
        overviewTab = addRenderableWidget(panelButton("overview", 103, 6, 27, button -> selectPage(Page.OVERVIEW)));
        statsTab = addRenderableWidget(panelButton("stats", 132, 6, 32, button -> selectPage(Page.STATS)));
        skillsTab = addRenderableWidget(panelButton("skills", 166, 6, 34, button -> selectPage(Page.SKILLS)));
        booksTab = addRenderableWidget(panelButton("books", 202, 6, 38, button -> selectPage(Page.BOOKS)));
        for (int i = 0; i < bookSlots.length; i++) {
            int index = i;
            bookSlots[i] = addRenderableWidget(panelButton("books", 12 + i * 57, 46, 53, button -> {
                selectedSlot = index;
                FamiliarBookSkill equipped = menu.equipped(index);
                if (equipped != null) { bookGroup = -1; bookFilter = 0; selectedBook = equipped.ordinal(); }
                updateBookControls();
            }));
        }
        previousBook = addRenderableWidget(panelButton("book.previous", 12, 68, 18, button -> browseBook(-1)));
        nextBook = addRenderableWidget(panelButton("book.next", 218, 68, 18, button -> browseBook(1)));
        bookAction = addRenderableWidget(panelButton("book.learn", 157, 115, 79, button -> {
            FamiliarBookSkill skill = BOOKS[selectedBook];
            int slot = menu.learned(skill) ? selectedSlot : -1;
            com.example.akaishi.forbidden.familiar.info.FamiliarBookNetwork.request(menu, skill, slot);
        }));
        groupButton = addRenderableWidget(panelButton("book.filter_all", 12, 28, 52, button -> {
            bookGroup = (bookGroup + 2) % 9 - 1;
            selectFirstBook();
        }));
        filterButton = addRenderableWidget(panelButton("book.filter_all", 66, 28, 54, button -> {
            bookFilter = (bookFilter + 1) % FILTERS.length;
            selectFirstBook();
        }));
        supplyRecipes = minecraft.level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING).stream()
                .filter(com.example.akaishi.forbidden.familiar.FamiliarCraftSupplies::supported)
                .filter(r -> minecraft.player.getRecipeBook().contains(r))
                // The request packet caps the id at 256 chars; a longer datapack id would throw in the button handler.
                .filter(r -> r.getId().toString().length() <= 256)
                .sorted(java.util.Comparator.comparing(r -> r.getId().toString())).toList();
        selectedRecipe = Math.min(selectedRecipe, Math.max(0, supplyRecipes.size() - 1));
        recipeButton = addRenderableWidget(panelButton("book.recipe", 13, 89, 222, button -> {
            if (!supplyRecipes.isEmpty()) selectedRecipe = Math.floorMod(selectedRecipe + (hasShiftDown() ? -1 : 1), supplyRecipes.size());
            updateBookControls();
        }));
        orderButton = addRenderableWidget(panelButton("book.order", 109, 115, 46, button ->
                com.example.akaishi.forbidden.familiar.info.FamiliarBookNetwork.request(menu, BOOKS[selectedBook], -2, supplyRecipes.isEmpty() ? "" : supplyRecipes.get(selectedRecipe).getId().toString())));
        String[] sections = {"skill.template", "skill.primary", "skill.secondary"};
        for (SkillSection section : SkillSection.values()) {
            int i = section.ordinal();
            skillTabs[i] = addRenderableWidget(panelButton(sections[i], 12 + i * 75, 32, 72, button -> {
                skillSection = section;
                updateSkillTabs();
            }));
        }
        nameInput = new EditBox(font, leftPos + 12, topPos + 29, 94, 14, label("name"));
        nameInput.setMaxLength(FamiliarData.MAX_NAME_LENGTH);
        nameInput.setHint(label("name"));
        nameInput.setTooltip(Tooltip.create(label("rename_hint")));
        if (draft != null) nameInput.setValue(draft);
        addRenderableWidget(nameInput);
        saveName = addRenderableWidget(panelButton("save_name", 109, 29, 39, button -> submitName()));
        nameInput.setResponder(ignored -> updateSaveButton());
        FamiliarMode[] modes = FamiliarMode.values();
        for (int i = 0; i < modes.length; i++) {
            modeButtons[i] = addRenderableWidget(new ModeButton(modes[i]));
        }
        selectPage(page);
    }

    private PanelButton panelButton(String key, int x, int y, int width, Button.OnPress callback) {
        return new PanelButton(Button.builder(label(key), callback).bounds(leftPos + x, topPos + y, width, 14));
    }

    private void selectPage(Page selected) {
        page = selected;
        boolean overview = page == Page.OVERVIEW;
        if (!overview) nameInput.setFocused(false);
        nameInput.setVisible(overview);
        saveName.visible = overview;
        for (ModeButton button : modeButtons) button.visible = overview;
        overviewTab.selected = overview;
        statsTab.selected = page == Page.STATS;
        skillsTab.selected = page == Page.SKILLS;
        booksTab.selected = page == Page.BOOKS;
        updateSkillTabs();
        updateButtons();
    }

    private void updateSkillTabs() {
        for (SkillSection section : SkillSection.values()) {
            PanelButton tab = skillTabs[section.ordinal()];
            tab.visible = page == Page.SKILLS;
            tab.selected = skillSection == section;
        }
    }

    private void submitName() {
        if (!saveName.active) return;
        FamiliarNameNetwork.requestRename(menu, FamiliarData.normalizeName(nameInput.getValue()));
        nameInput.setFocused(false);
        setFocused(null);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (nameInput.isFocused()) {
            if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
                submitName();
                return true;
            }
            if (nameInput.keyPressed(keyCode, scanCode, modifiers)) return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateButtons();
    }

    private void updateButtons() {
        FamiliarEntity familiar = menu.familiar();
        String current = familiar == null || familiar.getCustomName() == null ? "" : familiar.getCustomName().getString();
        if (familiar != null && !current.equals(seenName)) {
            seenName = current;
            if (!nameInput.isFocused()) nameInput.setValue(current);
        }
        updateSaveButton();
        for (ModeButton button : modeButtons) {
            button.active = menu.hasMode() && button.mode != menu.mode();
        }
        updateBookControls();
    }

    private void browseBook(int delta) {
        for (int i = 1; i <= BOOKS.length; i++) {
            int candidate = Math.floorMod(selectedBook + delta * i, BOOKS.length);
            if (matches(BOOKS[candidate])) { selectedBook = candidate; break; }
        }
        updateBookControls();
    }

    private boolean matches(FamiliarBookSkill skill) {
        if (bookGroup >= 0 && skill.group() != bookGroup) return false;
        FamiliarEntity f = menu.familiar();
        return switch (bookFilter) {
            case 1 -> f != null && f.levelValue() >= skill.minLevel() && skill.supports(f.template(), menu.bookTraits());
            case 2 -> menu.learned(skill);
            case 3 -> skill.craftable();
            case 4 -> !skill.craftable();
            default -> true;
        };
    }

    private void selectFirstBook() {
        selectedBook = BOOKS.length - 1;
        browseBook(1);
    }

    private void updateBookControls() {
        boolean visible = page == Page.BOOKS;
        previousBook.visible = nextBook.visible = bookAction.visible = visible;
        groupButton.visible = filterButton.visible = visible;
        orderButton.visible = recipeButton.visible = false;
        groupButton.setMessage(bookGroup < 0 ? label("book.filter_all") : label("book.group." + bookGroup));
        filterButton.setMessage(label("book.filter_" + FILTERS[bookFilter]));
        for (PanelButton slot : bookSlots) slot.visible = visible;
        if (!visible) return;
        FamiliarEntity familiar = menu.familiar();
        int unlocked = familiar == null ? 0 : FamiliarBookLoadout.unlockedSlots(familiar.levelValue());
        selectedSlot = Math.min(selectedSlot, Math.max(0, unlocked - 1));
        for (int i = 0; i < bookSlots.length; i++) {
            PanelButton slot = bookSlots[i];
            slot.active = i < unlocked;
            slot.selected = slot.active && i == selectedSlot;
            FamiliarBookSkill equipped = menu.equipped(i);
            Component caption = !slot.active ? label("book.locked", i * 3)
                    : label("book.slot", i + 1, equipped == null ? label("book.empty") : equipped.item().getDescription());
            slot.setMessage(caption);
        }
        FamiliarBookSkill skill = BOOKS[selectedBook];
        if (!matches(skill)) {
            int next = java.util.stream.IntStream.range(0, BOOKS.length).filter(i -> matches(BOOKS[i])).findFirst().orElse(-1);
            if (next < 0) {
                bookAction.visible = previousBook.visible = nextBook.visible = false;
                return;
            }
            selectedBook = next;
            skill = BOOKS[next];
        }
        orderButton.visible = familiar != null && menu.learned(skill) && familiar.hasEquippedSkill(skill)
                && com.example.akaishi.forbidden.familiar.FamiliarBookOrders.acceptsOrder(skill);
        recipeButton.visible = orderButton.visible && skill == FamiliarBookSkill.CRAFT_SUPPLIES;
        recipeButton.active = !supplyRecipes.isEmpty();
        if (recipeButton.visible) recipeButton.setMessage(supplyRecipes.isEmpty() ? label("book.no_recipes")
                : label("book.recipe",supplyRecipes.get(selectedRecipe).getResultItem(minecraft.level.registryAccess()).getHoverName()));
        orderButton.active = !menu.bookCombatLocked() && (!recipeButton.visible || recipeButton.active);
        boolean learned = menu.learned(skill);
        FamiliarBookSkill equipped = menu.equipped(selectedSlot);
        bookAction.setMessage(!learned ? label("book.learn") : equipped == skill ? label("book.remove")
                : label(equipped == null ? "book.equip" : "book.replace", selectedSlot + 1));
        bookAction.active = familiar != null && menu.profileReady() && !menu.bookCombatLocked() && skill.supports(familiar.template(), menu.bookTraits())
                && familiar.levelValue() >= skill.minLevel() && (learned || menuViewerHasBook(skill));
    }

    private boolean menuViewerHasBook(FamiliarBookSkill skill) {
        for (int i = FamiliarInfoMenu.INVENTORY_START; i < menu.slots.size(); i++) {
            if (menu.getSlot(i).getItem().is(skill.item())) return true;
        }
        return false;
    }

    private void updateSaveButton() {
        FamiliarEntity familiar = menu.familiar();
        String current = familiar == null || familiar.getCustomName() == null ? "" : familiar.getCustomName().getString();
        saveName.active = familiar != null && !FamiliarData.normalizeName(nameInput.getValue()).equals(current);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.fill(0, 0, imageWidth, imageHeight, 0xFF130E13);
        graphics.renderOutline(1, 1, imageWidth - 2, imageHeight - 2, RIM);
        graphics.fill(3, 3, imageWidth - 3, 24, 0xFF3C262B);
        graphics.fill(6, 23, imageWidth - 6, 24, 0xFFB47655);
        graphics.fill(7, 28, 151, 133, CARD);
        graphics.fill(155, 28, 241, 133, CARD);
        graphics.fill(7, 136, 176, 229, CARD);
        graphics.fill(180, 136, 241, 229, CARD);
        if (page == Page.STATS) {
            graphics.fill(7, 28, 241, 133, CARD);
            for (int i = 0; i < 6; i++) {
                int row = 44 + i * 14;
                if ((i & 1) == 0) graphics.fill(12, row, 236, row + 13, 0xFF302228);
            }
            graphics.fill(123, 34, 124, 130, DIVIDER);
        } else if (page == Page.SKILLS) {
            graphics.fill(7, 28, 241, 133, CARD);
            graphics.fill(12, 50, 236, 65, 0xFF3C262B);
            ruler(graphics, 12, 64, 236);
        } else if (page == Page.BOOKS) {
            graphics.fill(7, 28, 241, 133, CARD);
            graphics.fill(12, 66, 236, 111, SKILL_INSET);
            ruler(graphics, 12, 63, 236);
        } else {
            graphics.renderOutline(12, 46, 48, 57, RIM);
            graphics.fill(13, 47, 59, 102, 0xFF1A1218);
            ruler(graphics, 13, 105, 145);
        }
        ruler(graphics, 185, 154, 236);
        ruler(graphics, 185, 191, 236);
        Slot hotbar = menu.getSlot(FamiliarInfoMenu.HOTBAR_START);
        ruler(graphics, hotbar.x - 1, hotbar.y - 4, hotbar.x + 161);
        for (Slot slot : menu.slots) {
            boolean gear = slot.index < FamiliarInfoMenu.INVENTORY_START;
            GuiPrimitives.recessedSlot(graphics, slot.x, slot.y, 1, gear ? 0xFF9F6F57 : 0xFF674547,
                    0xFF191219, 0xFF100C11, gear ? GOLD : 0xFF8F5B50);
            if (gear && !slot.hasItem()) gearMark(graphics, slot);
        }
        graphics.pose().popPose();
        if (page == Page.OVERVIEW && menu.familiar() != null) {
            drawPortrait(graphics, menu.familiar(), mouseX, mouseY);
        }
    }

    private static void ruler(GuiGraphics graphics, int x, int y, int end) {
        graphics.fill(x, y, end, y + 1, DIVIDER);
        graphics.fill(x, y, x + 3, y + 1, RIM);
    }

    private static void gearMark(GuiGraphics graphics, Slot slot) {
        int x = slot.x + 8;
        int y = slot.y + 8;
        if (slot.index == FamiliarInfoMenu.EQUIPMENT_SLOT) {
            graphics.renderOutline(x - 4, y - 4, 8, 7, RIM);
            graphics.fill(x - 2, y + 3, x + 2, y + 4, RIM);
        } else {
            for (int row = -3; row <= 3; row++) {
                int span = 3 - Math.abs(row);
                graphics.fill(x - span, y + row, x - span + 1, y + row + 1, RIM);
                graphics.fill(x + span, y + row, x + span + 1, y + row + 1, RIM);
            }
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        text(graphics, fit(title, 90), 9, 10, GOLD);
        text(graphics, playerInventoryTitle, inventoryLabelX, inventoryLabelY, GOLD);
        text(graphics, Component.translatable(LANG + "gear"), 185, 140, GOLD);
        drawGearLabel(graphics, FamiliarInfoMenu.EQUIPMENT_SLOT, "equipment");
        drawGearLabel(graphics, FamiliarInfoMenu.ACCESSORY_SLOT, "accessory");

        if (page == Page.STATS) {
            drawStats(graphics);
            return;
        }
        if (page == Page.SKILLS) {
            drawSkills(graphics);
            return;
        }
        if (page == Page.BOOKS) {
            drawBooks(graphics);
            return;
        }
        text(graphics, Component.translatable(LANG + "behavior"), 160, 34, GOLD);
        FamiliarEntity familiar = menu.familiar();
        if (familiar == null) {
            text(graphics, Component.translatable(LANG + "loading"), 60, 49, MUTED);
            return;
        }
        FamiliarTemplateId template = familiar.template();
        text(graphics, Component.translatable(template.translationKey()), 64, 47, TEXT);
        Component level = Component.translatable(LANG + "level", familiar.levelValue());
        text(graphics, level, 36 - font.width(level) / 2, 91, MUTED);
        meter(graphics, "health", Math.round(familiar.getHealth()), Math.round(familiar.getMaxHealth()), 57, 0xFFC66A71);
        meter(graphics, "hunger", familiar.hunger(), FamiliarData.MAX_HUNGER, 69, 0xFFD6A461);
        meter(graphics, "mood", familiar.mood(), FamiliarData.MAX_MOOD, 81, 0xFF8DB8A3);
        int bond = familiar.affection();
        Component bondLine = label("bond_line", bond, Component.translatable(FamiliarBond.Tier.at(bond).key()));
        meter(graphics, bondLine, bond, FamiliarData.MAX_AFFECTION, 93, 0xFFCC98B0);
        drawSoul(graphics, "primary", SoulAffinity.byId(familiar.affinity()).orElse(null), menu.resonanceTier(), 13);
        drawSoul(graphics, "secondary", menu.secondAffinity(), menu.secondResonanceTier(), 82);
    }

    private Component bookStatus(FamiliarBookSkill skill, FamiliarEntity familiar) {
        if (familiar == null || !menu.profileReady()) return label("loading");
        if (menu.bookCombatLocked()) return label("book.in_combat");
        if (!skill.supports(familiar.template(), menu.bookTraits())) return label("book.form." + skill.id());
        if (familiar.levelValue() < skill.minLevel()) return label("book.requires_level", skill.minLevel());
        if (menu.learned(skill)) return label("book.learned");
        return label(menuViewerHasBook(skill) ? "book.available" : "book.missing");
    }

    private void drawBooks(GuiGraphics graphics) {
        FamiliarEntity familiar = menu.familiar();

        if (menu.profileReady()) {
            Component energy = label("book.energy", menu.templateEnergy(), menu.templateCapacity());
            text(graphics, energy, 235 - font.width(energy), 33, SOURCE_FILL);
        }
        FamiliarBookSkill skill = BOOKS[selectedBook];
        if (!matches(skill)) {
            text(graphics, label("book.filter_none"), 17, 74, MUTED);
            return;
        }
        graphics.renderItem(skill.item().getDefaultInstance(), 35, 67);
        text(graphics, fit(skill.item().getDescription(), 154), 56, 72, GOLD);
        List<FormattedCharSequence> lines = recipeButton.visible ? List.of() : font.split(label("book.detail." + skill.id()), 211);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            graphics.drawString(font, lines.get(i), 17, 88 + i * 10, TEXT, false);
        }
        text(graphics, fit(bookStatus(skill, familiar), orderButton.visible ? 93 : 141), 13, 118, MUTED);
    }

    private void drawStats(GuiGraphics graphics) {
        text(graphics, label("offense"), 15, 33, GOLD);
        text(graphics, label("defense"), 129, 33, GOLD);
        if (!menu.profileReady()) {
            text(graphics, label("loading"), 15, 46, MUTED);
            return;
        }
        for (int i = 0; i < STATS.length; i++) {
            FamiliarProfileStat stat = STATS[i];
            boolean left = (i & 1) == 0;
            int y = 47 + i / 2 * 14;
            Component caption = label("stat." + stat.key());
            Component value = Component.translatable(LANG + "value." + stat.key(), stat.format(menu.profileStat(stat)));
            int valueX = (left ? 119 : 233) - font.width(value);
            int labelX = left ? 15 : 129;
            text(graphics, fit(caption, Math.max(0, valueX - labelX - 4)), labelX, y, MUTED);
            text(graphics, value, valueX, y, TEXT);
        }
    }

    private record SkillBlock(String caption, Component details, int color) { }

    private record SkillPanel(Component name, int tier, SkillBlock base, SkillBlock bonus) { }

    private record TemplateCard(String skill, Component amount, int range, int cost, int cooldown) {
        private Component text(String suffix) { return FamiliarSkillText.text(skill + suffix); }

        private Component details() { return FamiliarSkillText.text(skill + ".detail", amount, range, cost, cooldown); }
    }

    private TemplateCard templateCard(FamiliarEntity familiar) {
        if (familiar == null || skillSection != SkillSection.TEMPLATE) return null;
        int cost = FamiliarTemplateSkillService.cost(familiar.template());
        if (cost == 0) return null;
        float points = menu.templateSkillAmount();
        Component amount = menu.profileReady() && Float.isFinite(points) && points > 0
                ? Component.literal(BigDecimal.valueOf(points).setScale(2, RoundingMode.HALF_UP)
                        .stripTrailingZeros().toPlainString())
                : Component.literal("—");
        return familiar.template() == FamiliarTemplateId.PARROT
                ? new TemplateCard("parrot_ward", amount, FamiliarTemplateSkillService.PARROT_RANGE, cost,
                        FamiliarTemplateSkillService.PARROT_COOLDOWN / 20)
                : new TemplateCard("bat_echo", amount, FamiliarTemplateSkillService.BAT_RANGE, cost,
                        FamiliarTemplateSkillService.BAT_COOLDOWN / 20);
    }

    private SkillPanel skillPanel(FamiliarEntity familiar) {
        if (familiar == null) return new SkillPanel(label("loading"), 0, null, null);
        FamiliarTemplateId template = familiar.template();
        boolean parrot = template == FamiliarTemplateId.PARROT;
        if (skillSection == SkillSection.TEMPLATE) {
            return new SkillPanel(Component.translatable(template.translationKey()), 0,
                    new SkillBlock("template_attack", FamiliarSkillText.text("melee",
                            FamiliarBehaviorService.baseAttackTicks(template)), TEXT),
                    new SkillBlock("template_traits", FamiliarSkillText.text("template_generic"), TEXT));
        }
        SoulAffinity main = SoulAffinity.byId(familiar.affinity()).orElse(null);
        boolean echo = skillSection == SkillSection.SECONDARY;
        SoulAffinity affinity = echo ? menu.secondAffinity() : main;
        int tier = echo ? menu.secondResonanceTier() : menu.resonanceTier();
        if (affinity == null || echo && (main == null || affinity == main || affinity.isVirtue() != main.isVirtue())) {
            return new SkillPanel(FamiliarSkillText.text(echo ? "no_secondary" : "no_primary"), 0,
                    new SkillBlock("unlock", FamiliarSkillText.text(echo ? "chimera" : "crystal"), MUTED), null);
        }
        if (tier < 1) return new SkillPanel(label("loading"), 0, null, null);
        FamiliarSkillText.Effects effects = FamiliarSkillText.describe(affinity, tier, echo, parrot);
        SkillBlock bonus = effects.auxiliary() == null
                ? new SkillBlock("progress", FamiliarSkillText.progression(affinity), TEXT)
                : new SkillBlock(tier >= 2 ? "auxiliary" : "locked", effects.auxiliary(), tier >= 2 ? TEXT : MUTED);
        return new SkillPanel(Component.translatable(affinity.translationKey()), tier,
                new SkillBlock("base", effects.base(), TEXT), bonus);
    }

    private String templateStatus(FamiliarEntity familiar, int cost) {
        if (!menu.profileReady()) return "loading";
        int seconds = menu.templateCooldownSeconds();
        if (!FamiliarTemplateSkillService.canUseNeeds(familiar)) return "template_needs";
        if (familiar.template() == FamiliarTemplateId.BAT && !FamiliarTemplateSkillService.battleMode(menu.mode()))
            return "template_mode";
        if (seconds > 0) return "template_cooldown";
        return menu.templateEnergy() < cost ? "template_low_energy" : "template_ready";
    }

    private Component statusText(String status) {
        return switch (status) {
            case "loading" -> label("loading");
            case "template_cooldown" -> FamiliarSkillText.text(status, menu.templateCooldownSeconds());
            default -> FamiliarSkillText.text(status);
        };
    }

    private void drawTemplateCard(GuiGraphics graphics, FamiliarEntity familiar, TemplateCard card) {
        Component identity = fit(Component.translatable(familiar.template().translationKey()), 78);
        int identityX = 213 - font.width(identity);
        graphics.fill(identityX - 4, 52, 217, 63, SKILL_INSET);
        text(graphics, identity, identityX, 54, MUTED);
        text(graphics, fit(card.text(""), identityX - 24), 17, 54, GOLD);

        graphics.fill(12, 68, 116, 112, SKILL_INSET);
        graphics.fill(120, 68, 236, 112, SKILL_INSET);
        text(graphics, fit(card.text(".effect"), 94), 17, 72, MUTED);
        graphics.pose().pushPose();
        graphics.pose().translate(17, 83, 0);
        graphics.pose().scale(1.5f, 1.5f, 1);
        text(graphics, fit(card.amount(), 62), 0, 0, GOLD);
        graphics.pose().popPose();
        text(graphics, fit(card.text(".trigger"), 94), 17, 102, TEXT);

        text(graphics, FamiliarSkillText.text("template_source"), 126, 72, MUTED);
        Component energy = menu.profileReady()
                ? Component.literal(menu.templateEnergy() + " / " + menu.templateCapacity()) : Component.literal("—");
        energy = fit(energy, 104);
        text(graphics, energy, 230 - font.width(energy), 83, SOURCE_FILL);
        int capacity = menu.profileReady() ? menu.templateCapacity() : 0;
        int fill = capacity > 0 ? Mth.clamp(Math.round(102f * menu.templateEnergy() / capacity), 0, 102) : 0;
        GuiPrimitives.progressBar(graphics, 126, 94, 104, 5, 1, fill, 0xFF100C11, SOURCE_FILL);
        if (capacity > 0) {
            int marker = 127 + Mth.clamp(Math.round(102f * card.cost() / capacity), 0, 101);
            graphics.fill(marker, 94, marker + 1, 99, GOLD);
        }
        String status = templateStatus(familiar, card.cost());
        text(graphics, fit(statusText(status), 104), 126, 102, "template_ready".equals(status) ? SOURCE_FILL : TEXT);

        ruler(graphics, 12, 114, 236);
        graphics.fill(86, 117, 87, 131, DIVIDER);
        graphics.fill(161, 117, 162, 131, DIVIDER);
        skillMetric(graphics, "template_range", card.range(), 13, 86);
        skillMetric(graphics, "template_cost", card.cost(), 87, 161);
        skillMetric(graphics, "template_recast", card.cooldown(), 162, 235);
    }

    private void skillMetric(GuiGraphics graphics, String key, int value, int x, int end) {
        Component heading = fit(FamiliarSkillText.text(key), end - x - 6);
        Component metric = fit(FamiliarSkillText.text(key + ".value", value), end - x - 6);
        text(graphics, heading, (x + end - font.width(heading)) / 2, 116, MUTED);
        text(graphics, metric, (x + end - font.width(metric)) / 2, 125, TEXT);
    }

    private void drawSkills(GuiGraphics graphics) {
        FamiliarEntity familiar = menu.familiar();
        TemplateCard card = templateCard(familiar);
        if (familiar != null) text(graphics, Component.literal("?"), 226, 54, GOLD);
        if (card != null) {
            drawTemplateCard(graphics, familiar, card);
            return;
        }
        SkillPanel panel = skillPanel(familiar);
        text(graphics, fit(panel.name(), 132), 17, 54, GOLD);
        if (panel.tier() > 0) {
            Component resonance = FamiliarSkillText.text("tier." + Mth.clamp(panel.tier(), 1, 3));
            text(graphics, resonance, 216 - font.width(resonance), 54, GOLD);
        }
        if (panel.bonus() == null) {
            drawSkillBlock(graphics, 68, 132, panel.base(), 15, 10);
        } else {
            drawSkillBlock(graphics, 66, 99, panel.base(), 10, 8);
            drawSkillBlock(graphics, 100, 133, panel.bonus(), 9, 8);
        }
    }

    private void drawSkillBlock(GuiGraphics graphics, int y, int bottom, SkillBlock block, int bodyOffset, int lineStep) {
        if (block == null) return;
        graphics.fill(12, y, 236, bottom, SKILL_INSET);
        text(graphics, FamiliarSkillText.text(block.caption()), 17, y + 2, GOLD);
        List<FormattedCharSequence> lines = font.split(block.details(), 214);
        for (int i = 0; i < Math.min(lines.size(), 3); i++) {
            graphics.drawString(font, lines.get(i), 17, y + bodyOffset + i * lineStep, block.color(), false);
        }
    }

    private void drawGearLabel(GuiGraphics graphics, int index, String key) {
        Slot slot = menu.getSlot(index);
        Component label = Component.translatable(LANG + key);
        text(graphics, label, slot.x + 8 - font.width(label) / 2, slot.y - 10, MUTED);
    }

    private void drawPortrait(GuiGraphics graphics, FamiliarEntity familiar, int mouseX, int mouseY) {
        int center = leftPos + 36;
        // The bat's feet already hover above its origin. Its wings set the limiting dimension.
        int scale = switch (familiar.template()) {
            case BAT -> 26;
            case DRAGON -> 30;
            case FROG -> 46;
            default -> 36;
        };
        int feet = topPos + (familiar.template() == FamiliarTemplateId.BAT ? 93 : 86);
        graphics.enableScissor(leftPos + 13, topPos + 47, leftPos + 59, topPos + 90);
        try {
            int dx = center - mouseX, dy = topPos + 66 - mouseY;
            if (minecraft.getEntityRenderDispatcher().getRenderer(familiar) instanceof FamiliarRenderer renderer) {
                renderer.drawPortrait(graphics, familiar, center, feet, scale, dx, dy);
            } else {
                InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, center, feet, scale, dx, dy, familiar);
            }
        } finally {
            graphics.disableScissor();
        }
    }

    private void meter(GuiGraphics graphics, String key, int value, int max, int y, int color) {
        meter(graphics, label(key, value, max), value, max, y, color);
    }

    private void meter(GuiGraphics graphics, Component line, int value, int max, int y, int color) {
        text(graphics, fit(line, 84), 64, y, TEXT);
        int fill = max > 0 ? Mth.clamp(Math.round(81f * value / max), 0, 81) : 0;
        GuiPrimitives.progressBar(graphics, 64, y + 8, 83, 4, 1, fill, 0xFF100C11, color);
    }

    private void drawSoul(GuiGraphics graphics, String key, SoulAffinity affinity, int tier, int x) {
        text(graphics, label(key), x, 108, MUTED);
        Component name = Component.translatable(affinity == null ? LANG + "none" : affinity.translationKey());
        text(graphics, name, x, 117, affinity == null ? MUTED : TEXT);
        if (affinity == null || tier <= 0) return;
        for (int i = 0; i < 3; i++) {
            int pip = x + i * 6;
            graphics.fill(pip, 127, pip + 4, 130, i < tier ? GOLD : DIVIDER);
        }
    }

    private Component fit(Component label, int width) {
        if (font.width(label) <= width) return label;
        return Component.literal(font.plainSubstrByWidth(label.getString(), Math.max(0, width - font.width("..."))) + "...");
    }

    private static Component label(String key, Object... args) { return Component.translatable(LANG + key, args); }

    private void text(GuiGraphics graphics, Component text, int x, int y, int color) {
        graphics.drawString(font, text, x, y, color, false);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (menu.getCarried().isEmpty() && page == Page.STATS && menu.profileReady()) {
            for (int i = 0; i < STATS.length; i++) {
                if (isHovering((i & 1) == 0 ? 13 : 127, 44 + i / 2 * 14, 109, 13, mouseX, mouseY)) {
                    graphics.renderTooltip(font, label("help." + STATS[i].key()), mouseX, mouseY);
                    break;
                }
            }
        } else if (menu.getCarried().isEmpty() && page == Page.OVERVIEW) {
            if (menu.familiar() != null && menu.resonanceTier() > 0 && SoulAffinity.byId(menu.familiar().affinity()).isPresent()
                    && isHovering(13, 126, 16, 5, mouseX, mouseY)) {
                resonanceTooltip(graphics, menu.resonanceTier(), mouseX, mouseY);
            } else if (menu.secondAffinity() != null && isHovering(82, 126, 16, 5, mouseX, mouseY)) {
                resonanceTooltip(graphics, menu.secondResonanceTier(), mouseX, mouseY);
            } else if (isHovering(64, 93, 83, 11, mouseX, mouseY)) {
                FamiliarEntity familiar = menu.familiar();
                if (familiar != null) {
                    var tier = FamiliarBond.Tier.at(familiar.affection());
                    var tooltip = Component.empty().append(label("affection", familiar.affection(), FamiliarData.MAX_AFFECTION))
                            .append("\n").append(Component.translatable(tier.key()))
                            .append("\n").append(Component.translatable(tier.key() + ".benefit"));
                    tooltip.append("\n\n").append(label("bond_last", Component.translatable(familiar.lastBondSource().key())));
                    var next = tier.next();
                    if (next != null) tooltip.append("\n").append(label("bond_next", next.minimum(), Component.translatable(next.key())))
                            .append("\n").append(Component.translatable(next.key() + ".benefit"));
                    tooltip.append("\n\n").append(label("affection_hint"));
                    graphics.renderTooltip(font, font.split(tooltip, 190), mouseX, mouseY);
                }
            }
        } else if (menu.getCarried().isEmpty() && page == Page.BOOKS) {
            FamiliarBookSkill skill = BOOKS[selectedBook];
            if (matches(skill) && isHovering(34, 66, 179, 17, mouseX, mouseY)) {
                graphics.renderTooltip(font, skill.item().getDefaultInstance(), mouseX, mouseY);
            } else if (!recipeButton.visible && matches(skill) && isHovering(12, 84, 224, 27, mouseX, mouseY)) {
                graphics.renderTooltip(font, font.split(label("book.detail." + skill.id()), 210), mouseX, mouseY);
            } else {
                for (PanelButton slot : bookSlots) {
                    if (slot.isMouseOver(mouseX, mouseY)) {
                        graphics.renderTooltip(font, slot.getMessage(), mouseX, mouseY);
                        break;
                    }
                }
            }
        } else if (menu.getCarried().isEmpty() && page == Page.SKILLS && menu.familiar() != null) {
            FamiliarEntity familiar = menu.familiar();
            TemplateCard card = templateCard(familiar);
            if (isHovering(221, 50, 15, 15, mouseX, mouseY)) {
                Component help = card != null ? card.details()
                        : FamiliarSkillText.text(skillSection == SkillSection.TEMPLATE ? "template_generic" : "rules");
                graphics.renderTooltip(font, font.split(help, 190), mouseX, mouseY);
            } else if (card != null && isHovering(126, 93, 104, 20, mouseX, mouseY)) {
                Component info = Component.empty().append(statusText(templateStatus(familiar, card.cost())))
                        .append("\n\n").append(FamiliarSkillText.text("template_source_hint", card.cost()));
                graphics.renderTooltip(font, font.split(info, 190), mouseX, mouseY);
            } else if (card == null && isHovering(12, 66, 224, 66, mouseX, mouseY)) {
                SkillPanel panel = skillPanel(familiar);
                SkillBlock block = panel.bonus() == null || mouseY < topPos + 99 ? panel.base() : panel.bonus();
                if (block != null && font.split(block.details(), 214).size() > 3) {
                    graphics.renderTooltip(font, font.split(block.details(), 190), mouseX, mouseY);
                }
            }
        }
    }

    private void resonanceTooltip(GuiGraphics graphics, int tier, int mouseX, int mouseY) {
        graphics.renderTooltip(font, Component.translatable(LANG + "resonance", tier), mouseX, mouseY);
    }

    private final class PanelButton extends Button {
        private boolean selected;

        private PanelButton(Button.Builder builder) { super(builder); }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY();
            boolean highlight = selected || isHoveredOrFocused();
            graphics.fill(x, y, x + getWidth(), y + getHeight(), highlight ? GOLD : RIM);
            graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1, selected ? 0xFF5D372C : CARD);
            Component display = fit(getMessage(), getWidth() - 4);
            text(graphics, display, x + (getWidth() - font.width(display)) / 2, y + 3,
                    selected ? GOLD : active ? TEXT : MUTED);
        }
    }

    private final class ModeButton extends Button {
        private final FamiliarMode mode;

        private ModeButton(FamiliarMode mode) {
            super(Button.builder(Component.translatable(mode.translationKey()), button ->
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, mode.ordinal()))
                    .bounds(leftPos + 160, topPos + 46 + mode.ordinal() * 17, 76, 15));
            this.mode = mode;
        }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            boolean selected = menu.hasMode() && menu.mode() == mode;
            boolean highlight = isHoveredOrFocused();
            graphics.fill(x, y, x + getWidth(), y + getHeight(), selected || highlight ? GOLD : RIM);
            graphics.fill(x + 1, y + 1, x + getWidth() - 1, y + getHeight() - 1,
                    selected ? 0xFF5D372C : highlight ? 0xFF483033 : 0xFF302329);
            if (selected) graphics.fill(x + 3, y + 4, x + 5, y + 11, GOLD);
            text(graphics, getMessage(), x + 9, y + 4, selected ? GOLD : active ? TEXT : MUTED);
        }
    }
}
