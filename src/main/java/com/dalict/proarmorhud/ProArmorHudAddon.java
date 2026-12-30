package com.dalict.proarmorhud;

import com.dalict.proarmorhud.hud.ArmorHudElement;
import com.dalict.proarmorhud.modules.ProArmorHud;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ProArmorHudAddon extends MeteorAddon {
    public static final String NAME = "Pro Armor HUD";
    public static final Logger LOG = LoggerFactory.getLogger("pro-armor-hud");

    @Override
    public void onInitialize() {
        LOG.info("Initializing {}", NAME);

        Modules.get().add(new ProArmorHud());

        // Same id as Meteor's built-in Armor element, so it gets replaced and HUD configs
        // that already contain it load the extended version.
        Hud.get().register(ArmorHudElement.INFO);
    }

    @Override
    public String getPackage() {
        return "com.dalict.proarmorhud";
    }
}
