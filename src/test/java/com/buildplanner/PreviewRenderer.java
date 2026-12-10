package com.buildplanner;

import com.google.gson.Gson;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Renders real Swing components, not an HTML mockup. No game or account needed. */
public final class PreviewRenderer
{
    static void layout(Component c)
    {
        // Like Swing's own revalidation: forget cached sizes, then lay out top-down.
        invalidateAll(c); layoutTree(c);
    }
    private static void layoutTree(Component c)
    {
        if(c instanceof Container) { ((Container)c).doLayout(); for(Component child:((Container)c).getComponents())layoutTree(child); }
    }
    private static void invalidateAll(Component c)
    {
        c.invalidate();
        if(c instanceof Container) for(Component child:((Container)c).getComponents())invalidateAll(child);
    }
    public static void main(String[] args) throws Exception
    {
        PlannerView[] panel = new PlannerView[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                // The same look and feel and fonts the RuneLite client installs, so previews match the game.
                net.runelite.client.ui.laf.RuneLiteLAF.setup();
                // -Dpreview.size=SMALL|MEDIUM|LARGE|EXTRA_LARGE and -Dpreview.font=RUNESCAPE|CLEAR, like the settings.
                SidebarStyle.use(BuildPlannerConfig.TextSize.valueOf(System.getProperty("preview.size","MEDIUM")),
                    BuildPlannerConfig.FontStyle.valueOf(System.getProperty("preview.font","RUNESCAPE")));
                Catalogue c=Catalogue.load(new Gson());Planner p=Planner.fresh(c);p.rename("House upgrades");
                p.add("gilded-altar",1,false);p.add("table-armour-stand",2,false);p.add("mahogany-cargo-hold",1,false);
                p.owned("Mahogany plank",12);p.owned("Mithril nails",64);
                String recipeId = args.length > 1 ? args[1] : "mahogany-cargo-hold";
                BufferedImage suppliedImage = args.length > 2 ? ImageIO.read(new File(args[2])) : null;
                p.add("oak-chair",1,false);p.complete(p.current().entries.get(p.current().entries.size()-1),true);
                // Optional folder of <item id>.png game icons (-Dpreview.icons=...), for previews only.
                File icons=new File(System.getProperty("preview.icons","build/preview-icons"));
                java.util.function.BiConsumer<Integer,java.util.function.Consumer<BufferedImage>> items=(id,ready)->{
                    File f=new File(icons,id+".png");
                    if(f.isFile()) try{ready.accept(ImageIO.read(f));}catch(java.io.IOException e){ready.accept(null);}
                };
                PlannerView v=new PlannerView(new Gson(), c,p,()->{},s->{}, (recipe, ready) -> {
                    if (recipe.id.equals(recipeId) && suppliedImage != null) ready.accept(suppliedImage);
                    else items.accept(recipe.iconItemId,ready);
                }, items);
                v.bankHighlight(()->false,on->{});
                v.updateLevels(53,58);
                panel[0]=v;
                v.setSize(242,800);v.searchFor(c.get(recipeId).name);v.chooseRecipe(recipeId);
            }catch(Exception ex){throw new RuntimeException(ex);}
        });
        SwingUtilities.invokeAndWait(() -> {
            try {
                PlannerView v=panel[0];
                File dir=new File(args.length>0?args[0]:"build/previews");dir.mkdirs();
                for(int tab=0;tab<4;tab++) {
                    v.selectTab(tab);for(int i=0;i<4;i++)layout(v);
                    BufferedImage img=new BufferedImage(242,800,BufferedImage.TYPE_INT_RGB);Graphics2D g=img.createGraphics();v.printAll(g);g.dispose();ImageIO.write(img,"png",new File(dir,"panel-"+tab+".png"));
                }
                v.selectTab(0);v.searchFor("");v.selectRoom("Kitchen");
                for(int i=0;i<4;i++)layout(v);
                BufferedImage rooms=new BufferedImage(242,800,BufferedImage.TYPE_INT_RGB);
                Graphics2D roomGraphics=rooms.createGraphics();v.printAll(roomGraphics);roomGraphics.dispose();
                ImageIO.write(rooms,"png",new File(dir,"room-filter.png"));
                // Explicit sample data for layout inspection, not fetched/live prices.
                v.updateSupplies(new Supplies.Snapshot(java.util.Map.of(8782,10L,4822,64L,32889,9L),
                    java.util.Map.of(8782,2L),true,System.currentTimeMillis(),
                    java.util.Map.of(8782,2000L,4822,50L,32889,1000L,2359,800L,954,60L),
                    java.util.Set.of(),System.currentTimeMillis(),"Example prices (not live)"));
                v.selectTab(2);for(int i=0;i<4;i++)layout(v);
                BufferedImage example=new BufferedImage(242,800,BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics=example.createGraphics();v.printAll(graphics);graphics.dispose();
                ImageIO.write(example,"png",new File(dir,"materials-example.png"));
                javax.swing.JPanel update=UpdateDialog.content(Announcement.title("0.1.9-beta",true,ReleaseInfo.version()),
                    Announcement.load(),()->{},()->{});
                java.awt.Dimension size=update.getPreferredSize();update.setSize(size);
                for(int i=0;i<4;i++)layout(update);
                BufferedImage notice=new BufferedImage(size.width,size.height,BufferedImage.TYPE_INT_RGB);
                Graphics2D noticeGraphics=notice.createGraphics();update.printAll(noticeGraphics);noticeGraphics.dispose();
                ImageIO.write(notice,"png",new File(dir,"update-notice.png"));
            }catch(Exception ex){throw new RuntimeException(ex);}
        });
    }
}
