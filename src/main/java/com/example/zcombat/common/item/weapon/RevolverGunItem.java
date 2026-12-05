package com.example.zcombat.common.item.weapon;

/**
 * Double-action revolver (S&amp;W Model 29): semi-automatic trigger, the whole cylinder is
 * emptied and reloaded at once (speed loader). The heavy trigger pull is expressed through the
 * low "rpm" in its JSON; the cylinder / hammer motion is purely visual.
 */
public class RevolverGunItem extends SemiAutoGunItem {
    public RevolverGunItem(Properties properties) {
        super(properties);
    }
}
