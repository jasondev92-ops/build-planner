package com.buildplanner;

import com.google.gson.Gson;
import java.util.Map;
import java.util.Set;
import javax.swing.SwingUtilities;
import org.junit.Test;
import static org.junit.Assert.*;

public class FeaturesTest
{
    private final Gson gson = new Gson();
    private final Catalogue catalogue = Catalogue.load(gson);

    @Test public void completionPersistsAndUndoRestoresRequirements()
    {
        Planner p = Planner.fresh(catalogue);
        p.add("oak-chair", 2, false);
        Planner.Entry e = p.current().entries.get(0);
        p.complete(e, true);
        assertTrue(p.materials().isEmpty());
        p = Planner.decode(catalogue, gson, p.encode(gson));
        assertTrue(p.current().entries.get(0).completed);
        p.complete(p.current().entries.get(0), false);
        assertEquals(4L, p.materials().get(0).required);
    }
    @Test public void addingCompletedRecipeCreatesActiveBuildAndUndoMerges()
    {
        Planner p = Planner.fresh(catalogue); p.add("oak-chair",2,false);
        Planner.Entry done = p.current().entries.get(0); p.complete(done,true);
        p.add("oak-chair",3,false);
        assertEquals(2,p.current().entries.size());
        assertEquals(6L,p.materials().get(0).required);
        p.complete(done,false);
        assertEquals(1,p.current().entries.size());
        assertEquals(10L,p.materials().get(0).required);
    }
    @Test public void mergeOverflowDoesNotLoseCompletionHistory()
    {
        Planner p = Planner.fresh(catalogue); p.add("oak-chair",1,false);
        Planner.Entry done = p.current().entries.get(0); p.complete(done,true);
        p.add("oak-chair",Planner.MAX_QUANTITY,false);
        try { p.complete(done,false); fail(); } catch (IllegalArgumentException expected) { }
        assertTrue(done.completed); assertEquals(2,p.current().entries.size());
    }
    @Test public void completedChainsAndOtherProjectsDoNotPolluteShoppingList()
    {
        Planner p = Planner.fresh(catalogue); p.add("ornate-jewellery-box",1,true);
        p.complete(p.current().entries.get(0),true);
        assertTrue(p.materials().isEmpty());
        assertTrue(p.shoppingList().contains("Completed:"));
        p.create("Second"); p.add("oak-chair",1,false);
        assertEquals(1,p.materials().size());
    }
    @Test public void oldSavesDefaultToUnfinished()
    {
        Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);
        String old=p.encode(gson).replace(",\"completed\":false", "");
        Planner read=Planner.decode(catalogue,gson,old);
        assertFalse(read.current().entries.get(0).completed);
        assertEquals(2L,read.materials().get(0).required);
    }
    @Test public void levelsAreUnknownOfflineAndUpdateWithoutChangingSelection() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            PlannerView v=new PlannerView(new Gson(), catalogue,Planner.fresh(catalogue),()->{},s->{});
            v.searchFor("Oak chair");v.chooseRecipe("oak-chair");
            assertTrue(v.levelText().contains("?"));
            v.updateLevels(18,1);assertTrue(v.levelText().contains("✗"));
            v.updateLevels(19,1);assertTrue(v.levelText().contains("✓"));
            assertEquals("oak-chair",v.recipeList().getSelectedValue().id);
            v.selectShortcut(1);assertEquals(1,v.recipeList().getModel().getSize());
            v.updateLevels(18,1);assertEquals(0,v.recipeList().getModel().getSize());
            v.updateLevels(-1,-1);assertEquals(0,v.recipeList().getModel().getSize());
        });
    }
    @Test public void materialsFilterNeedsKnownCountsAndSupportsManualMode() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);
            PlannerView v=new PlannerView(new Gson(), catalogue,p,()->{},s->{});
            v.searchFor("Oak chair");v.selectShortcut(2);
            assertEquals(0,v.recipeList().getModel().getSize());
            v.updateSupplies(new Supplies.Snapshot(Map.of(8778,2L),Map.of(),true,1,Map.of(),Set.of(),0,"Test"));
            assertEquals(2,v.recipeList().getModel().getSize());
            v.chooseRecipe("oak-chair"); assertEquals("oak-chair", v.recipeList().getSelectedValue().id);
            v.updateSupplies(Supplies.Snapshot.empty());
            assertEquals(0,v.recipeList().getModel().getSize());
            p.current().manualCounts=true;p.owned("Oak plank",2);
            v.updateSupplies(Supplies.Snapshot.empty());
            assertEquals(2,v.recipeList().getModel().getSize());
            v.chooseRecipe("oak-chair"); assertEquals("oak-chair", v.recipeList().getSelectedValue().id);
        });
    }
    @Test public void bankHighlightIsOptInWithRuneLiteConfigMetadata() throws Exception
    {
        assertFalse(new BuildPlannerConfig() {}.highlightBank());
        assertEquals("buildplanner",BuildPlannerConfig.class.getAnnotation(net.runelite.client.config.ConfigGroup.class).value());
        assertEquals("highlightBank",BuildPlannerConfig.class.getMethod("highlightBank")
            .getAnnotation(net.runelite.client.config.ConfigItem.class).keyName());
    }
    @Test public void bankHighlightsFollowActiveProjectAndExcludeCompletedBuilds()
    {
        Planner p=Planner.fresh(catalogue);Supplies mapping=new Supplies(gson);
        p.add("oak-chair",1,false);
        assertEquals(Set.of(8778),BuildPlannerPlugin.requiredItemIds(p,mapping));
        Planner.Project first=p.current();
        p.create("Other");p.add("cat-basket",1,false);
        Set<Integer> ids=BuildPlannerPlugin.requiredItemIds(p,mapping);
        assertTrue(ids.contains(960));assertTrue(ids.contains(1539));assertFalse(ids.contains(8778));
        p.select(first);p.complete(first.entries.get(0),true);
        assertTrue(BuildPlannerPlugin.requiredItemIds(p,mapping).isEmpty());
    }
    @Test public void overlayToggleAndPlaceholderAreRespected() throws Exception
    {
        BuildPlannerPlugin plugin=new BuildPlannerPlugin();
        java.lang.reflect.Field items=BuildPlannerPlugin.class.getDeclaredField("bankItems");
        items.setAccessible(true);items.set(plugin,Set.of(8778));
        boolean[] enabled={false};
        BuildBankOverlay overlay=new BuildBankOverlay(plugin,new BuildPlannerConfig() {
            @Override public boolean highlightBank() { return enabled[0]; }
        });
        java.awt.image.BufferedImage image=new java.awt.image.BufferedImage(40,40,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g=image.createGraphics();
        net.runelite.api.widgets.WidgetItem oak=new net.runelite.api.widgets.WidgetItem(8778,2,new java.awt.Rectangle(2,2,30,30),null,null);
        overlay.renderItemOverlay(g,8778,oak);assertEquals(0,image.getRGB(2,2));
        enabled[0]=true;
        overlay.renderItemOverlay(g,960,oak);assertEquals(0,image.getRGB(2,2));
        overlay.renderItemOverlay(g,8778,new net.runelite.api.widgets.WidgetItem(8778,0,new java.awt.Rectangle(2,2,30,30),null,null));
        assertEquals(0,image.getRGB(2,2));
        overlay.renderItemOverlay(g,8778,oak);assertNotEquals(0,image.getRGB(2,2));
        assertEquals(0,image.getRGB(35,35));g.dispose();
    }

    @Test public void catalogueCorrectionsKeepToolsOutOfShoppingLists()
    {
        Recipe keg=catalogue.get("keg");
        assertFalse(keg.materials.containsKey("Barrel stand"));
        assertTrue(keg.tools.contains("Barrel stand"));
        assertFalse(catalogue.get("gale-catcher").materials.containsKey("Captured wind mote"));
        Recipe sail=catalogue.get("table-black-sail");
        assertEquals(Map.of("Black dye",10L),sail.materials);
        assertTrue(sail.notes.contains("existing sail"));
    }
    @Test public void coinRequirementsHaveFaceValueWithoutGeQuote()
    {
        Supplies.Row row=new Supplies(gson).calculate(
            java.util.List.of(new Planner.Material("Coins",1000,250)),true,Supplies.Snapshot.empty()).get(0);
        assertEquals(1L,row.unitPrice); assertEquals(750L,row.missing);
        assertEquals(java.math.BigInteger.valueOf(750),row.cost(row.missing));
    }
    @Test public void constructionFilterIncludesHouseAndOtherConstruction()
    {
        assertEquals(739,catalogue.search("","Construction","All boats").size());
        assertEquals(182,catalogue.search("","Sailing","All boats").size());
        assertEquals("0.1.11-beta",ReleaseInfo.version());
        assertEquals("https://github.com/jasondev92-ops/build-planner/issues/new/choose",ReleaseInfo.feedbackUrl());
    }
    @Test public void freshProfilesDoNotInheritAnotherProfilesSavedPlan()
    {
        Planner existing = Planner.fresh(catalogue);
        existing.rename("Private test project");
        existing.add("oak-chair", 3, false);
        existing.owned("Oak plank", 4);
        String saved = existing.encode(gson);
        for (String empty : new String[]{null, "", "   "}) {
            Planner fresh = Planner.decode(catalogue, gson, empty);
            assertEquals(1, fresh.state.projects.size());
            assertEquals("My builds", fresh.current().name);
            assertTrue(fresh.current().entries.isEmpty());
            assertTrue(fresh.current().owned.isEmpty());
            assertTrue(fresh.materials().isEmpty());
        }
        Planner restored = Planner.decode(catalogue, gson, saved);
        assertEquals("Private test project", restored.current().name);
        assertEquals(3, restored.current().entries.get(0).quantity);
        assertEquals(Long.valueOf(4), restored.current().owned.get("Oak plank"));
    }
    @Test public void roomFilterIncludesSharedFurnitureAndExcludesOtherActivities()
    {
        assertEquals(24,catalogue.rooms().size());
        assertEquals(Set.of("Parlour"),Set.copyOf(catalogue.get("oak-chair").rooms));
        assertEquals(Set.of("Parlour","Quest hall","Study"),Set.copyOf(catalogue.get("table-oak-bookcase").rooms));
        assertEquals(Set.of("oak-chair","table-oak-armchair"),catalogue.search("oak chair","All","All boats","Parlour").stream().map(r -> r.id).collect(java.util.stream.Collectors.toSet()));
        assertEquals(2,catalogue.search("oak chair","Construction","All boats","Parlour").size());
        assertTrue(catalogue.search("","Sailing","All boats","Kitchen").isEmpty());
        assertFalse(catalogue.get("table-oak-chair-mahogany-homes").rooms.contains("Parlour"));
        assertEquals(921,catalogue.search("","All","All boats","All rooms").size());
        assertFalse(catalogue.get("table-boundary-stones").rooms.contains("Superior garden"));
        assertTrue(catalogue.get("table-marble-wall").rooms.containsAll(java.util.List.of("Formal garden","Superior garden")));
        assertFalse(catalogue.get("table-brown-rug").rooms.contains("League hall"));
        assertTrue(catalogue.get("table-rug").rooms.contains("League hall"));
    }
    @Test public void roomDropdownCombinesWithSearchAndResetsForSailing() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            PlannerView v=new PlannerView(gson,catalogue,Planner.fresh(catalogue),()->{},s->{});
            v.selectRoom("Parlour");v.searchFor("Oak chair");
            assertEquals(2,v.recipeList().getModel().getSize());
            v.selectRoom("Kitchen");assertEquals(0,v.recipeList().getModel().getSize());
            v.searchFor("");v.selectCategory("Sailing");
            assertFalse(v.roomFilterEnabled());assertEquals(182,v.recipeList().getModel().getSize());
            v.selectCategory("Construction");assertTrue(v.roomFilterEnabled());
            assertEquals(739,v.recipeList().getModel().getSize());
        });
    }
    @Test public void materialCardsPreserveUnknownAndKnownCountsAndPrices() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",2,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});v.selectTab(2);
            assertNotNull(named(v,"materialSummary"));
            assertNotNull("Before the bank is seen, one banner explains what to do",named(v,"bankBanner"));
            assertTrue(namedText(v,"materialCard:Oak plank").contains("? / 4"));
            assertTrue(namedText(v,"materialCard:Oak plank").contains("Open your bank to count"));
            assertFalse(namedText(v,"materialCard:Oak plank").contains("Short"));
            v.updateSupplies(new Supplies.Snapshot(Map.of(8778,2L),Map.of(8778,1L),true,1L,
                Map.of(8778,500L),Set.of(),1L,"Test prices"));
            assertNull("Banner goes once the bank has been seen",named(v,"bankBanner"));
            String text=namedText(v,"materialCard:Oak plank");
            assertTrue(text.contains("3 / 4"));assertTrue(text.contains("Bank 2"));assertTrue(text.contains("Inv 1"));
            assertTrue(text.contains("Short 1"));assertTrue(text.contains("500 gp each"));
            assertTrue(text.contains("500 gp to buy"));
            assertEquals("Short is red, like the checklist",ProjectChecklistOverlay.SHORT,named(v,"materialAmount:Oak plank").getForeground());
            assertTrue(namedText(v,"materialSummary").contains("1 short"));
            assertTrue(v.shoppingListText().contains("Need 4"));
            assertTrue("Copied list keeps the full wording",v.shoppingListText().contains("Missing cost: 500 gp"));
        });
    }
    @Test public void manualMaterialCardCanMarkAllOwned() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",2,false);p.current().manualCounts=true;
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});v.selectTab(2);
            assertNull("Manual mode never asks you to open the bank",named(v,"bankBanner"));
            assertTrue(clickButton(named(v,"materialCard:Oak plank"),"Have all"));
            assertEquals(Long.valueOf(4),p.current().owned.get("Oak plank"));
            assertTrue(namedText(v,"materialCard:Oak plank").contains("4 / 4"));
            assertTrue(namedText(v,"materialCard:Oak plank").contains("Set aside 4"));
            assertTrue(namedText(v,"materialSummary").contains("All ready"));
        });
    }
    @Test public void descriptionsExplainFunctionsWithoutPlaceholderText()
    {
        for(Recipe r:catalogue.search("","All","All boats")) {
            assertNotNull(r.description);assertFalse(r.description.isBlank());
            assertFalse(r.id,r.description.startsWith("Build or make"));
            assertFalse(r.id,r.description.contains("An island amenity built at a dedicated hotspot"));
        }
        assertTrue(catalogue.get("table-armour-stand").description.contains("Smithing"));
        assertTrue(catalogue.get("table-spirit-tree-construction").description.contains("network"));
        assertTrue(catalogue.get("table-oak-tree-construction").description.contains("cannot be chopped"));
        assertTrue(catalogue.get("table-mythical-cape-mounted").description.contains("teleport"));
    }
    private static void assertVisibleButtonBounds(java.awt.Component c,String text)
    {
        if(c instanceof javax.swing.JButton && text.equals(((javax.swing.JButton)c).getText())) {
            java.awt.Component child=c;
            while(child.getParent()!=null) {
                assertTrue(text,child.getWidth()>0 && child.getHeight()>0);
                assertTrue(text,child.getY()>=0 && child.getY()+child.getHeight()<=child.getParent().getHeight());
                child=child.getParent();
            }
        }
        if(c instanceof java.awt.Container)for(java.awt.Component child:((java.awt.Container)c).getComponents())assertVisibleButtonBounds(child,text);
    }
    private static String namedText(java.awt.Component component, String name)
    {
        if (name.equals(component.getName())) return componentText(component);
        if (component instanceof java.awt.Container)
            for (java.awt.Component child:((java.awt.Container)component).getComponents()) {
                String text=namedText(child,name);if(text!=null)return text;
            }
        return null;
    }
    private static String componentText(java.awt.Component c)
    {
        if(c instanceof javax.swing.JTextArea)return ((javax.swing.JTextArea)c).getText();
        if(c instanceof javax.swing.JLabel)return ((javax.swing.JLabel)c).getText();
        if(c instanceof java.awt.Container) {
            java.awt.Container container=(java.awt.Container)c;
            if(container.getLayout() instanceof java.awt.BorderLayout) {
                java.awt.BorderLayout layout=(java.awt.BorderLayout)container.getLayout();
                java.awt.Component amount=layout.getLayoutComponent(java.awt.BorderLayout.EAST);
                java.awt.Component material=layout.getLayoutComponent(java.awt.BorderLayout.CENTER);
                if(amount instanceof javax.swing.JLabel && (material instanceof javax.swing.JTextArea || material instanceof javax.swing.JLabel))
                    return componentText(amount)+" × "+componentText(material);
            }
            StringBuilder text=new StringBuilder();
            for(java.awt.Component child:container.getComponents())text.append(componentText(child)).append('\n');
            return text.toString();
        }
        return "";
    }
    private static java.awt.Component named(java.awt.Component c,String name)
    {
        if(name.equals(c.getName()))return c;
        if(c instanceof java.awt.Container)for(java.awt.Component child:((java.awt.Container)c).getComponents()) {
            java.awt.Component found=named(child,name);if(found!=null)return found;
        }
        return null;
    }
    @Test public void collapsedCardsStayCollapsedAcrossRefreshAndRoomFiltering() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",2,false);p.add("gilded-altar",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
            assertTrue(named(v,"planBody:oak-chair").isVisible());
            ((javax.swing.JButton)named(v,"planToggle:oak-chair")).doClick();
            assertFalse(named(v,"planBody:oak-chair").isVisible());
            assertTrue(named(v,"planBody:gilded-altar").isVisible());
            v.searchFor("Oak chair");v.chooseRecipe("oak-chair");v.addSelected();
            assertFalse(named(v,"planBody:oak-chair").isVisible());
            assertTrue(namedText(v,"planMaterials:oak-chair").contains("6 × Oak plank"));
            int all=p.materials().size();
            v.selectPlanRoom("Chapel");assertNull(named(v,"planBody:oak-chair"));
            assertNotNull(named(v,"planBody:gilded-altar"));assertEquals(all,p.materials().size());
            v.selectPlanRoom("All rooms");assertFalse(named(v,"planBody:oak-chair").isVisible());
            ((javax.swing.JButton)named(v,"planToggle:oak-chair")).doClick();
            assertTrue(named(v,"planBody:oak-chair").isVisible());
            assertTrue(componentText(v).contains("Parlour"));
            assertTrue(componentText(v).contains("Chapel"));
        });
    }
    @Test public void planCardsShowSeparateQuantityAndChainMaterials() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",3,false);p.add("ornate-jewellery-box",2,true);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
            String chair=namedText(v,"planMaterials:oak-chair");
            assertTrue(chair.contains("Total for 3 builds / actions"));
            assertTrue(chair.contains("6 × Oak plank"));assertFalse(chair.contains("Gold leaf"));
            String chain=namedText(v,"planMaterials:ornate-jewellery-box");
            p.requirements("ornate-jewellery-box",2,true).forEach((name,n)->assertTrue(chain.contains(n+" × "+name)));
            assertTrue(chain.contains("6 × Games necklace(8)"));
        });
    }
    @Test public void planCardRefreshesAfterAddingAndCompleting() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
            v.searchFor("Oak chair");v.chooseRecipe("oak-chair");v.addSelected();
            assertTrue(namedText(v,"planMaterials:oak-chair").contains("4 × Oak plank"));
            assertTrue(clickButton(v,"✓ Mark built"));
            assertTrue(namedText(v,"planSubtitle:oak-chair").contains("✓ Built"));
            assertFalse("Built cards fold away",named(v,"planBody:oak-chair").isVisible());
            assertTrue(namedText(v,"planSummary").contains("1 done"));
            assertTrue(p.materials().isEmpty());
            assertTrue(clickButton(v,"Undo"));
            assertEquals("Parlour",namedText(v,"planSubtitle:oak-chair"));
            assertTrue(named(v,"planBody:oak-chair").isVisible());
            assertTrue(namedText(v,"planMaterials:oak-chair").contains("4 × Oak plank"));
            assertEquals(4L,p.materials().get(0).required);
        });
    }
    private static boolean clickButton(java.awt.Component component,String label)
    {
        if(component instanceof javax.swing.JButton && label.equals(((javax.swing.JButton)component).getText())) {
            ((javax.swing.JButton)component).doClick();return true;
        }
        if(component instanceof java.awt.Container)
            for(java.awt.Component child:((java.awt.Container)component).getComponents())if(clickButton(child,label))return true;
        return false;
    }


    @Test public void planCardButtonsChangeQuantityAndRemove() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);p.add("gilded-altar",1,false);
            int[] saves={0};
            PlannerView v=new PlannerView(gson,catalogue,p,()->saves[0]++,s->{});
            assertEquals("2 builds · 0 done",namedText(v,"planSummary"));
            assertFalse("Can't go below one",((javax.swing.JButton)named(named(v,"planQuantity:oak-chair"),"planQuantity:oak-chair:value").getParent().getComponent(0)).isEnabled());
            assertTrue(clickButton(named(v,"planQuantity:oak-chair"),"+"));
            assertEquals(2,p.current().entries.get(0).quantity);
            assertTrue(namedText(v,"planMaterials:oak-chair").contains("4 × Oak plank"));
            assertTrue(clickButton(named(v,"planQuantity:oak-chair"),"−"));
            assertEquals(1,p.current().entries.get(0).quantity);
            ((javax.swing.JButton)named(v,"planRemove:oak-chair")).doClick();
            assertEquals(1,p.current().entries.size());
            assertNull(named(v,"planCard:oak-chair"));
            assertEquals("1 build · 0 done",namedText(v,"planSummary"));
            assertEquals(3,saves[0]);
        });
    }
    @Test public void upgradeCardsSayWhatMustBeBuiltFirst() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("mahogany-magic-wardrobe",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
            assertEquals("Upgrade · build Carved teak magic wardrobe first",namedText(v,"planSubtitle:mahogany-magic-wardrobe"));
            p.current().entries.clear();p.add("mahogany-magic-wardrobe",1,true);
            v.selectPlanRoom("Chapel");v.selectPlanRoom("All rooms");
            assertEquals("Includes earlier upgrades",namedText(v,"planSubtitle:mahogany-magic-wardrobe"));
        });
    }
    @Test public void showInBankSwitchesTheExistingHighlightSetting() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});v.selectTab(2);
            assertNull("Hidden until the plugin connects it",named(v,"showInBank"));
            boolean[] on={false};
            v.bankHighlight(()->on[0],value->on[0]=value);
            javax.swing.JButton bank=(javax.swing.JButton)named(v,"showInBank");
            assertEquals("Show in bank",bank.getText());
            bank.doClick();assertTrue(on[0]);
            assertEquals("✓ Showing in bank",((javax.swing.JButton)named(v,"showInBank")).getText());
            on[0]=false;v.bankHighlightChanged();
            assertEquals("Show in bank",((javax.swing.JButton)named(v,"showInBank")).getText());
            assertNotNull(named(v,"materialProgress"));assertNotNull(named(v,"materialLegend"));
        });
    }
    @Test public void countModeSwitchIsSavedPerProject() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});v.selectTab(2);
            ((SidebarStyle.Segmented)named(v,"countMode")).select("Manual");
            assertTrue(p.current().manualCounts);
            assertTrue(namedText(v,"materialCard:Oak plank").contains("Set aside 0"));
            ((SidebarStyle.Segmented)named(v,"countMode")).select("Automatic");
            assertFalse(p.current().manualCounts);
        });
    }
    @Test public void infoLeadsWithThisVersionAndFoldsTheRest() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            java.util.List<String> links=new java.util.ArrayList<>();
            PlannerView v=new PlannerView(gson,catalogue,Planner.fresh(catalogue),()->{},links::add);v.selectTab(3);
            String news=namedText(v,"whatsNew");
            assertTrue(news.contains("What's new in "+ReleaseInfo.version()));
            assertTrue(news.contains("Earlier versions"));
            for(String[] topic:PlannerView.HELP) assertNotNull(topic[0],named(v,"foldout:"+topic[0]));
            ((javax.swing.JButton)named(v,"feedback")).doClick();
            assertEquals(ReleaseInfo.feedbackUrl(),links.get(0));
            assertEquals(3,v.selectedTab());
        });
    }
    @Test public void releaseNotesSplitIntoThisVersionAndEarlier()
    {
        String[] parts=ReleaseNotes.split("0.1.11-beta\n\n• New look\n\nPreviously in 0.1.10\n\n• Checklist");
        assertEquals("• New look",parts[0]);
        assertTrue(parts[1].startsWith("Previously in 0.1.10"));
        assertEquals("",ReleaseNotes.split("Only notes")[1]);
        assertFalse(ReleaseNotes.split(ReleaseInfo.changes())[0].contains("Previously in"));
    }


    @Test public void typedAmountsKeepTheirFullRanges()
    {
        // Manual counts: 0 to Planner.MAX_OWNED, past the int limit, as before 0.1.11.
        assertEquals(3_000_000_000L,PlannerView.parseAmount("3,000,000,000",0,Planner.MAX_OWNED));
        assertEquals(0L,PlannerView.parseAmount(" 0 ",0,Planner.MAX_OWNED));
        assertEquals(Planner.MAX_OWNED,PlannerView.parseAmount(Long.toString(Planner.MAX_OWNED),0,Planner.MAX_OWNED));
        for(String bad:new String[]{Long.toString(Planner.MAX_OWNED+1),"-1","","abc","1.5","99999999999999999999"})
            try{PlannerView.parseAmount(bad,0,Planner.MAX_OWNED);fail(bad);}catch(IllegalArgumentException expected){}
        // Build amounts: 1 to Planner.MAX_QUANTITY, never zero.
        assertEquals(1L,PlannerView.parseAmount("1",1,Planner.MAX_QUANTITY));
        assertEquals((long)Planner.MAX_QUANTITY,PlannerView.parseAmount("1,000,000",1,Planner.MAX_QUANTITY));
        for(String bad:new String[]{"0","1000001"})
            try{PlannerView.parseAmount(bad,1,Planner.MAX_QUANTITY);fail(bad);}catch(IllegalArgumentException expected){
                assertTrue(expected.getMessage().contains("1 to 1,000,000"));}
        // The planner itself still stores the large manual count.
        Planner p=Planner.fresh(catalogue);p.owned("Oak plank",3_000_000_000L);
        assertEquals(Long.valueOf(3_000_000_000L),Planner.decode(catalogue,gson,p.encode(gson)).current().owned.get("Oak plank"));
    }


    @Test public void tabsAndSwitchesWorkFromTheKeyboard() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            Planner p=Planner.fresh(catalogue);p.add("oak-chair",1,false);
            PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
            javax.swing.JComponent tabs=(javax.swing.JComponent)named(v,"tabRow");
            assertTrue("Tab reaches the tabs",tabs.isFocusable());
            press(tabs,"RIGHT");assertEquals(1,v.selectedTab());
            press(tabs,"LEFT");press(tabs,"LEFT");assertEquals("Wraps around",3,v.selectedTab());
            v.selectTab(0);
            SidebarStyle.Segmented type=(SidebarStyle.Segmented)named(v,"segment:All").getParent();
            assertTrue(type.isFocusable());
            press(type,"RIGHT");assertEquals("Construction",type.value());assertEquals(739,v.recipeList().getModel().getSize());
            press(type,"RIGHT");press(type,"RIGHT");assertEquals("Stops at the end","Sailing",type.value());
            assertFalse(v.roomFilterEnabled());
            press(type,"UP");assertEquals("Construction",type.value());
            v.selectTab(2);
            SidebarStyle.Segmented mode=(SidebarStyle.Segmented)named(v,"countMode");
            press(mode,"RIGHT");assertTrue(p.current().manualCounts);
            mode=(SidebarStyle.Segmented)named(v,"countMode");
            press(mode,"LEFT");assertFalse(p.current().manualCounts);
        });
    }
    private static void press(javax.swing.JComponent c,String key)
    {
        Object name=c.getInputMap(javax.swing.JComponent.WHEN_FOCUSED).get(javax.swing.KeyStroke.getKeyStroke(key));
        assertNotNull(key,name);
        c.getActionMap().get(name).actionPerformed(new java.awt.event.ActionEvent(c,0,key));
    }


    @Test public void everyTextSizeAndFontFitsTheSidebar() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            try {
                for (BuildPlannerConfig.FontStyle style : BuildPlannerConfig.FontStyle.values())
                    for (BuildPlannerConfig.TextSize size : BuildPlannerConfig.TextSize.values()) {
                        SidebarStyle.use(size, style);
                        Planner p=Planner.fresh(catalogue);p.add("gilded-altar",1,false);p.add("table-armour-stand",2,false);
                        p.add("mahogany-cargo-hold",1,false);p.add("oak-chair",1,false);p.complete(p.current().entries.get(3),true);
                        PlannerView v=new PlannerView(gson,catalogue,p,()->{},s->{});
                        v.bankHighlight(()->false,on->{});v.onShowUpdate(()->{});
                        v.searchFor("Mahogany cargo hold");v.updateLevels(53,58);
                        v.setSize(242,1400);
                        for(int tab=0;tab<4;tab++){
                            v.selectTab(tab);PreviewRenderer.layout(v);PreviewRenderer.layout(v);
                            assertNothingCutOff(v,size+" "+style+" tab "+tab);
                        }
                    }
            } finally { SidebarStyle.use(BuildPlannerConfig.TextSize.MEDIUM, BuildPlannerConfig.FontStyle.RUNESCAPE); }
        });
    }
    /** No visible button or plain label is narrower than its words, and nothing runs past its parent's right edge. */
    private static void assertNothingCutOff(java.awt.Component c,String where)
    {
        if(!c.isVisible()||c instanceof javax.swing.JComboBox||c instanceof javax.swing.JList||c instanceof javax.swing.JScrollBar)return;
        if(c.getParent()!=null&&c.getWidth()>0&&!(c.getParent() instanceof javax.swing.JViewport))
            assertTrue(where+": "+describe(c)+" runs past its parent",c.getX()+c.getWidth()<=c.getParent().getWidth()+1);
        String text=c instanceof javax.swing.AbstractButton?((javax.swing.AbstractButton)c).getText()
            :c instanceof javax.swing.JLabel?((javax.swing.JLabel)c).getText():null;
        if(text!=null&&text.length()>1&&!text.startsWith("<html>")&&c.getWidth()>0){
            int needed=c.getFontMetrics(c.getFont()).stringWidth(text);
            java.awt.Insets in=((javax.swing.JComponent)c).getInsets();
            assertTrue(where+": \""+text+"\" is cut off ("+c.getWidth()+" < "+(needed+in.left+in.right)+")",
                c.getWidth()+2>=needed+in.left+in.right);
        }
        if(c instanceof java.awt.Container)for(java.awt.Component k:((java.awt.Container)c).getComponents())assertNothingCutOff(k,where);
    }
    private static String describe(java.awt.Component c){return c.getClass().getSimpleName()+(c.getName()==null?"":" "+c.getName());}
    @Test public void displayAndUpdateSettingsHaveSafeDefaultsAndStableKeys() throws Exception
    {
        BuildPlannerConfig d=new BuildPlannerConfig(){};
        assertEquals(BuildPlannerConfig.TextSize.MEDIUM,d.textSize());
        assertEquals(BuildPlannerConfig.FontStyle.RUNESCAPE,d.fontStyle());
        assertTrue(d.showUpdateMessages());assertFalse(d.showUpdateMessageNow());
        for(String key:new String[]{"textSize","fontStyle","showUpdateMessages","showUpdateMessageNow"})
            assertNotNull(key,java.util.Arrays.stream(BuildPlannerConfig.class.getMethods())
                .map(m->m.getAnnotation(net.runelite.client.config.ConfigItem.class)).filter(java.util.Objects::nonNull)
                .filter(a->a.keyName().equals(key)).findFirst().orElse(null));
        assertEquals("Extra large",BuildPlannerConfig.TextSize.EXTRA_LARGE.toString());
        assertEquals("Clear (plain)",BuildPlannerConfig.FontStyle.CLEAR.toString());
    }
    @Test public void textSizesGrowAndClearIsAPlainFont() throws Exception
    {
        try {
            int last=0;
            for(BuildPlannerConfig.TextSize size:BuildPlannerConfig.TextSize.values()){
                SidebarStyle.use(size,BuildPlannerConfig.FontStyle.RUNESCAPE);
                assertTrue(size+" is bigger than the size before it",SidebarStyle.line()>last);last=SidebarStyle.line();
            }
            SidebarStyle.use(BuildPlannerConfig.TextSize.SMALL,BuildPlannerConfig.FontStyle.RUNESCAPE);int small=SidebarStyle.line();
            SidebarStyle.use(BuildPlannerConfig.TextSize.MEDIUM,BuildPlannerConfig.FontStyle.RUNESCAPE);
            assertTrue("Medium (the new default) is larger than 0.1.11's first look",SidebarStyle.line()>small);
            SidebarStyle.use(BuildPlannerConfig.TextSize.MEDIUM,BuildPlannerConfig.FontStyle.CLEAR);
            assertFalse(SidebarStyle.small().getFamily().startsWith("RuneScape"));
            SwingUtilities.invokeAndWait(() -> {
                PlannerView v=new PlannerView(gson,catalogue,Planner.fresh(catalogue),()->{},s->{});
                assertEquals("The panel is built with the chosen font",SidebarStyle.regular(),named(v,"tab:Find").getFont());
            });
        } finally { SidebarStyle.use(BuildPlannerConfig.TextSize.MEDIUM, BuildPlannerConfig.FontStyle.RUNESCAPE); }
    }
    @Test public void infoButtonReopensTheUpdateMessage() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            PlannerView v=new PlannerView(gson,catalogue,Planner.fresh(catalogue),()->{},s->{});
            assertFalse("Hidden until the plugin connects it",named(v,"seeUpdateMessage").isVisible());
            int[] shown={0};v.onShowUpdate(()->shown[0]++);
            assertTrue(named(v,"seeUpdateMessage").isVisible());
            ((javax.swing.JButton)named(v,"seeUpdateMessage")).doClick();
            assertEquals(1,shown[0]);
        });
    }

}
