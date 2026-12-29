# Ping For It

Ping For It is a fork of Ping Wheel with target-aware pings.

![Pinging blocks](.github/in-game-pinging-blocks.png)

## Release

- Loaders: Fabric, Forge, and NeoForge
- Mod ID: `pingforit`

## Build and Verify

Build and verify the three loader jars from the repository root with JDK 21.

On Windows, in PowerShell:

```powershell
$env:GRADLE_OPTS = '-Dfile.encoding=UTF-8'
.\gradlew.bat --no-daemon build
.\gradlew.bat --no-daemon verifyModIdentity
```

On macOS or Linux, in a shell:

```sh
export GRADLE_OPTS='-Dfile.encoding=UTF-8'
./gradlew --no-daemon build
./gradlew --no-daemon verifyModIdentity
```

## Documentation for developers

See the [documentation guide](docs/README.md) for detailed design notes.

## Beta status

This is a beta release. We're still quickly testing the mod itself, modding Minecraft, and exploring what should be added / changed as a target-aware collaboration mod.

## Original mod?

The fork has its own identity and protocol, and does not migrate the original protocol. No interoperability guarantee when both mods are installed.

## Special Thanks

- **LukenSkyne** and other contributors for creating the original [Ping Wheel](https://github.com/LukenSkyne/Minecraft-Ping-Wheel), and sharing it under MIT license.
- Contributors of **[Kando](https://github.com/kando-menu/kando)** for inspiring the wheel and gusture awareness mode, and sharing its source code under MIT license.
- **SHARK_oi** for providing the icon while I was still deciding.
