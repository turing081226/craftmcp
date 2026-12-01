# MobMorph

Paper 1.20.1 / Java 17 plugin. **Requires [ProtocolLib](https://github.com/dmulloy2/ProtocolLib/releases) 5.1.0+.** Use `/morph <mob>` to become a mob and `/morph off` to return to your player appearance. Tab completion lists every spawnable living entity type supported by this Paper version.

## Commands

| Command | Effect |
|---|---|
| `/morph <mob>` | Become that mob |
| `/morph off` | Return to your player appearance |
| `/morph self` | See yourself as the mob in third-person view (F5); toggles |

## Controls

| Input | Action |
|---|---|
| Left-click | The mob's melee attack: uses the mob's attack damage, a 1-second attack cooldown and on-hit effects (cave spider/bee poison, wither skeleton wither, husk hunger, iron golem toss, hoglin/ravager knockback, ...) |
| Right-click (use key) | Fire the selected special attack (below) |
| **Swap-hands key** (F by default) | Switch between special attack 1 and 2 (mobs with two attacks). The client does not send Alt to the server, so the swap-hands key is used instead. |

Mobs with a special attack get an **attack item** (the mob's spawn egg) in a free hotbar slot. Hold it and right-click: an empty-handed right-click in the air is never sent to the server. Its name shows the selected attack. It cannot be dropped or put into containers, and it is removed when the morph ends. In-game messages and the item's tooltip show the player's own key bindings.
| Double-tap jump | Fly (flying mobs only) |

| Mob | Attack 1 | Attack 2 |
|---|---|---|
| skeleton / stray / illusioner | arrow (stray: slowness arrow) | illusioner: blind target |
| pillager / piglin | crossbow bolt | |
| drowned | throw trident | |
| blaze | 3-fireball burst | |
| ghast | charge, then explosive fireball | |
| wither | wither skull | blue skull |
| ender dragon | dragon fireball | wing knockback |
| snow golem | snowball | |
| llama / trader llama | spit | |
| witch | splash potion chosen like a real witch (slowness / poison / weakness / harming) | drink healing potion |
| shulker | homing bullet at aimed target | |
| evoker | line of fangs | ring of fangs |
| enderman | teleport to the looked-at block | |
| warden | sonic boom (1.7 s charge, passes through walls) | |
| guardian / elder guardian | laser beam locked on the target | elder: mining fatigue curse |
| creeper | ignite (swells, explodes; you survive) | |
| goat | ram | |
| camel | dash | |
| ravager | roar | |
| pufferfish | puff up and poison | |

Flying mobs (allay, bat, bee, blaze, ender dragon, ghast, parrot, phantom, vex, wither) can fly at a mob-specific speed and take no fall damage. Other traits: nether mobs are fire immune, water and undead mobs do not drown, chickens fall slowly, spiders climb the wall they face (sneak to stop), and slimes, magma cubes, rabbits, goats and frogs jump higher. Hostile mobs do not target a player disguised as a hostile mob until that player attacks them.

Explosions and fire follow the `mobGriefing` game rule. Damage is dealt by the player, so normal server rules such as PvP settings still apply.

## How it works

- Through ProtocolLib, other players' clients are told that the morphed player's own entity is the mob: the player-spawn packet is replaced by a mob-spawn packet with the same entity id. Every movement, rotation, hurt flash and death animation of the player therefore drives the mob model directly, and clients use the mob's hitbox when attacking it. No extra entity exists on the server.
- Player-only metadata, attributes and equipment are filtered out; observers see only the mob's own weapon (skeleton bow, vindicator axe, ...). Mob animations such as creeper swelling, ghast charging, evoker spell casting, the guardian laser, iron golem attacks and the warden sonic boom are sent as mob metadata/entity events.
- The player is silent; the mob's ambient, step, hurt and death sounds play instead.
- `/morph self` sends only the morphed player a client-side copy of the mob (in a no-collision team `mobmorph_self`) and hides their own player model on their own client.

## First-person mob skin

While morphed, the player's own skin is replaced with a mob-themed skin. In first person the bare arm shows the mob's skin or fur; the inventory preview and the tab-list head show the mob too.

The vanilla client only shows skins that Mojang hosts and signs, so the plugin cannot send a PNG directly. The skins are built and signed once, ahead of time:

```powershell
# 1. Paint a 64x64 player skin for each mob from the 1.20.1 client jar (offline).
#    Output: plugin_template/morph/skins/<mob>.png plus _preview.png (contact sheet). Edit any PNG by hand if you like.
java plugin_template/morph/tools/MobSkinTool.java render

# 2. Get them signed through MineSkin (free API key: https://account.mineskin.org/keys).
#    Writes plugin_template/morph/src/main/resources/skins.yml; signatures never expire. Re-running skips signed mobs (--force redoes them).
java plugin_template/morph/tools/MobSkinTool.java sign --key <MineSkin key>

# 3. Rebuild the plugin (skins.yml is bundled), or copy skins.yml to mc_server/plugins/MobMorph/skins.yml.
```

The tool maps each face of the mob model's head, body, arm and leg boxes onto the player skin layout, and adds overlays such as enderman and spider eyes, sheep wool, stray clothing and villager noses. Mobs without a model mapping use the most detailed patch of their texture. `--only zombie,creeper` limits either step to some mobs.

The skin is applied with Paper's `Player#setPlayerProfile`. This makes the player's own client respawn in place (same world, inventory, effects and flight kept), so the screen hitches once when a morph starts and once when it ends. A mob with no entry in `skins.yml` keeps the normal player skin. After dying as a mob, the real skin returns on respawn.

## Limitations

- The morphed player's own camera height and their server-side hitbox (block collision, projectile hits) stay player-sized on Paper 1.20.1. On Paper 1.20.5 or newer the plugin automatically uses the `scale` attribute to resize them. 1.20.1 has no clean server-side alternative. Moving the camera to another entity (the spectate packet) stops the client from accepting movement input, riding a fake entity takes away movement control, and forcing the crawl pose only gives 0.4-block eyes at crawling speed.
- The player's name tag is not shown above the mob.
- ProtocolLib logs one warning about a changed packet type the first time a disguised player is shown; this is expected.
- Spider wall climbing is triggered by facing an adjacent wall, because the server cannot see movement keys.

## Build and install

From the repository root:

```powershell
.\plugin_template\gradlew.bat -p plugin_template/morph build
```

Copy `plugin_template/morph/build/libs/MobMorph.jar` and `ProtocolLib.jar` to `mc_server/plugins/` and restart Paper. The `mobmorph.use` permission is enabled for everyone by default.
