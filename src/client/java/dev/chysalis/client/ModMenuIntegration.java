package dev.chysalis.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Mod Menu entrypoint: the "Configure" button opens ChysalisConfigScreen. Only loaded when Mod Menu is present. */
public class ModMenuIntegration implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ChysalisConfigScreen::new;
    }
}
