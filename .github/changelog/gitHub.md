**Changelog:**  
2.4.0
* Update the melonDS core to upstream master and port the latest renderer to OpenGL ES
* Adapt software and OpenGL frame presentation and screenshots to the new renderer API
* Update BIOS and DSi parameter handling for the new core

2.3.0
* Sync the DSi SD card folder while the emulator is paused instead of only on exit
* Propagate file deletions between the SD card and the synced folder
* Translate the multiplayer, DSi SD card and button skin options into French, Spanish, Italian, Indonesian, Russian and Brazilian Portuguese

2.2.1
* Keep the configuration classes read by native code and the Gson-persisted background model from being obfuscated
* Fix backgrounds not surviving an app restart in release builds

2.2.0
* Add DSi SD card folder sync: pick a directory and changes are imported on boot and exported on exit
* Show a toast when a LAN session fails to start or join, and hide full sessions from discovery
* Backport DSi SD card and NWifi fixes from upstream melonDS

2.1.0
* Add local multiplayer with LAN host/join sessions and session discovery
* Add DSi SD card support with configurable image, size and read-only mode
* Add customizable button skins: built-in styles, custom images and opacity
* Add new display filters: Super Eagle, FXAA, CRT and Dot matrix
* Add local multiplayer shortcut to the ROM list overflow menu
* Complete Simplified Chinese translation
* Fix OpenGLContext.cpp build error