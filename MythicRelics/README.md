# MythicRelics (Paper 1.21.11)

Build:   mvn clean package        (needs JDK 21 + Maven)
Install: copy target/MythicRelics.jar into your server's /plugins folder, restart.

Commands (permission mythicrelics.give, OP by default):
  /relic list
  /relic give <type> [player]

Relics: amethyst (purple), ruby (red), emerald (green), sapphire (blue),
        topaz (gold), rose_quartz (pink), void (dark violet)

Right-click a relic to fire a colored beam. Edit the Relic enum in
MythicRelics.java to change colors, damage, cooldowns, or on-hit effects.
