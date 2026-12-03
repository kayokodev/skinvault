<div align="center">

# 🌌 SkinVault

A streamlined, modern client-side Fabric mod for managing, saving, and instantly switching between your favorite Minecraft skins.

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11-brightgreen?style=for-the-badge&logo=minecraft&logoColor=white)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/Loader-Fabric-orange?style=for-the-badge&logo=fabric)](https://fabricmc.net/)
[![Java](https://img.shields.io/badge/Java-21-red?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net/)
[![License](https://img.shields.io/github/license/kayokodev/skinvault?style=for-the-badge)](LICENSE)

[![Release](https://img.shields.io/github/v/release/kayokodev/skinvault?style=flat-square)](https://github.com/kayokodev/skinvault/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/kayokodev/skinvault/build.yml?style=flat-square)](https://github.com/kayokodev/skinvault/actions)
[![Stars](https://img.shields.io/github/stars/kayokodev/skinvault?style=flat-square)](https://github.com/kayokodev/skinvault/stargazers)
[![Issues](https://img.shields.io/github/issues/kayokodev/skinvault?style=flat-square)](https://github.com/kayokodev/skinvault/issues)

</div>

## ✨ Features

- **💾 Local Skin Storage:** Save your favorite skin URLs locally with distinct names.
- **🔍 Real-Time Search:** Instantly filter through your list using the built-in search bar.
- **🔄 One-Click Application:** Instantly push skin update commands with a single click.
- **⬆️ Direct File Upload:** Upload a skin `.png` straight from your computer via the [MineSkin](https://mineskin.org) API and apply it in one click.
- **🛠️ Full CRUD Controls:** Effortlessly add, edit, or delete skin entries inside a smooth custom modal interface.
- **🕊️ Lightweight & Client-Side:** Purely client-side configuration. No server footprint required.

## ⚙️ Dependencies

SkinVault requires the following libraries to run:
* **[Fabric Loader](https://fabricmc.net/)**
* **[Fabric API](https://modrinth.com/mod/fabric-api)**
* **[owo-lib](https://modrinth.com/mod/owo-lib)**
* **[Fabric Language Kotlin](https://modrinth.com/mod/fabric-language-kotlin)**

## 📦 Installation

1. Download and install the **Fabric Loader**.
2. Download **Fabric API** and **owo-lib** and drop them into your Minecraft installation's `mods` folder.
3. Download the latest version of **SkinVault** from the Modrinth project page.
4. Put the SkinVault `.jar` file into your `mods` folder.
5. Launch the game!

## 🚀 Usage

* Open the Skin Vault interface via your configured hotkey *(default keybind can be set in Minecraft's Controls menu)*.
* Click the **`+` (Plus)** button to add a skin by entering its name and direct URL.
* Clicking on any skin name button will automatically run the background integration command:
  ```text
  /skin url <your-saved-url>
  ```
* Use the **Edit** (pencil) or **Delete** (trash) icons to modify your library anytime. All changes autosave instantly.

## ⬆️ Uploading a Skin File (MineSkin)

SkinVault can turn a skin `.png` on your computer into a link and save it to your list automatically, using the [MineSkin](https://mineskin.org) API.

1. Create a free account at [account.mineskin.org](https://account.mineskin.org) and generate an API key at [account.mineskin.org/keys](https://account.mineskin.org/keys).
2. Open `config/skinvault/config.json` (it's created the first time you press **Upload**) and paste your key:
   ```json
   {
     "apiKey": "msk_...",
     "visibility": "unlisted",
     "variant": "auto"
   }
   ```
3. In the Skin Vault screen, press **Upload** and pick a `.png`, or simply **drag the file onto the window**.
4. When it finishes, the skin appears in your list. Click it to apply as usual.

Good to know:
- Skins must be **64x64** (or legacy 64x32) PNGs. Anything else is rejected locally, before it can use up a MineSkin credit.
- Each *new* skin uses one MineSkin credit. Uploading a skin that already exists is free.
- `visibility` can be `unlisted` (default: not shown in MineSkin's public gallery), `public` or `private`. `variant` can be `auto` (default), `classic` or `slim`.
- **Keep your API key private.** It's stored only in `config.json` and is never written to `skins.json`, so sharing your skin list is safe.
- Uploaded skins are saved as `textures.minecraft.net` links, so they keep working even if you later remove the file.

## 🔨 Building From Source
 If you prefer to compile the mod yourself, build via the Gradle wrapper:
 ```bash
 ./gradlew build
 ```
 Once completed, your freshly compiled build will be generated in:
 ```text
 build/libs/
 ```
## 📄 License
 This project is open-source software licensed under the **Apache License 2.0**.