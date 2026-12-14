/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  arc.graphics.Texture
 *  arc.graphics.g2d.TextureRegion
 *  arc.scene.Element
 *  arc.scene.style.Drawable
 *  arc.scene.style.TextureRegionDrawable
 *  arc.scene.ui.Image
 *  arc.scene.ui.layout.Table
 *  arc.util.Log
 *  arc.util.Scaling
 *  mindustry.Vars
 *  mindustry.mod.Mods$LoadedMod
 *  mindustry.ui.dialogs.BaseDialog
 */
package ai;

import arc.graphics.Texture;
import arc.graphics.g2d.TextureRegion;
import arc.scene.Element;
import arc.scene.style.Drawable;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.Image;
import arc.scene.ui.layout.Table;
import arc.util.Log;
import arc.util.Scaling;
import mindustry.Vars;
import mindustry.mod.Mods;
import mindustry.ui.dialogs.BaseDialog;

public class WelcomeDialog
extends BaseDialog {
    public WelcomeDialog() {
        super("\u6b22\u8fce");
        this.addCloseButton();
        Table table = new Table();
        try {
            Mods.LoadedMod loadedMod = Vars.mods.locateMod("\u7834\u6653");
            Texture texture = loadedMod != null ? loadedMod.iconTexture : null;
            Log.info((Object)("[\u7834\u6653] locateMod=" + (loadedMod != null) + ", iconTexture=" + (texture != null)));
            if (texture != null) {
                TextureRegion textureRegion = new TextureRegion(texture);
                Image image = new Image((Drawable)new TextureRegionDrawable(textureRegion));
                image.setScaling(Scaling.fit);
                table.add((Element)image).size(96.0f).pad(8.0f).row();
            }
        }
        catch (Exception exception) {
            Log.err((String)"[\u7834\u6653] \u52a0\u8f7d icon \u5931\u8d25", (Throwable)exception);
        }
        table.add((CharSequence)"\u6b22\u8fce\u6e38\u73a9\u7834\u6653 Mod\uff01").pad(4.0f).row();
        this.cont.add((Element)table).center();
    }
}

