# ViaProxyPeaks

ViaProxyPeaks is a standalone Minecraft protocol proxy forked from [ViaProxy](https://github.com/ViaVersion/ViaProxy). It builds [ViaBedrockPeaks](https://github.com/Peaks2000/ViaBedrockPeaks) from the pinned source revision used by [ViaFabricPlusPeaks 6.12.19](https://github.com/Peaks2000/ViaFabricPlusPeaks/releases/tag/6.12.19), including its Bedrock packet translation, mappings, and movement and mounting fixes.

The proxy uses the signed WebRTC M159 build for NetherNet on Windows and Linux (x86-64 and ARM64) and macOS (ARM64). The build verifies the [signed inputs](vendor/maven) and checks the packaged classes and native libraries against them. Use https:// for authenticated servers that support it. Automatic HTTP fallback is limited to self-signed LAN connections.

The proxy retains ViaProxy’s account and user interface integrations. Fabric client mixins and the Fabric LAN and friends menu require ViaFabricPlusPeaks in Minecraft. It also builds [ViaLegacyPeaks](https://github.com/Peaks2000/ViaLegacyPeaks) from a pinned source revision for servers up to 1.7.10. The other Via libraries use ViaProxy's upstream dependencies.

### Bedrock skins

To see other players’ Bedrock skins through the proxy, install ViaFabricPlusPeaks 6.10.5 or newer on the Java 26.4.1 client. Join the proxy with **Java 26.4.1** selected and set the proxy target to **Bedrock**. The client keeps its own Java skin. Other players can change skins during play.

ViaProxyPeaks forwards skin data to Java 26.4.1 clients without requiring them to announce their mods. Vanilla clients ignore these messages and show default skins. If nobody uses the client mod, set `proxy.forward-bedrock-skins` to `false` in `viaproxy.yml` to save bandwidth. No skin upload service is used.

Build with JDK 25:

```sh
git clone --recurse-submodules https://github.com/Peaks2000/ViaProxyPeaks.git
cd ViaProxyPeaks
./gradlew build
```

The executable JAR is in `build/libs/`.
Using it is very simple, just run the jar file, and it will start a user interface where everything can be configured.  
For a full user guide go to the [Usage for Players](#usage-for-players-gui) section or the [Usage for Server Owners](#usage-for-server-owners-config) section.

## Supported Server versions
- Release (1.0.0 - 26.4.1)
- Beta (b1.0 - b1.8.1)
- Alpha (a1.0.13 - a1.2.6)
- Classic (c0.0.15 - c0.30 including [CPE](https://wiki.vg/Classic_Protocol_Extension))
- April Fools (3D Shareware, 20w14infinite, 25w14craftmine)
- Combat Snapshots (Combat Test 8c)
- Bedrock Edition 26.70

## Supported Client versions
- Release (1.7.2 - 26.4.1)
- April Fools (3D Shareware, 25w14craftmine)
- Bedrock Edition (Requires the [Geyser plugin](https://geysermc.org/download))
- Beta 1.7.3 (Requires the [Beta2Release plugin](https://github.com/ViaVersionAddons/ViaProxyBeta2Release))
- Classic, Alpha, Beta, Release 1.0 - 1.6.4 (Only passthrough)

ViaProxy supports joining to any of the listed server version from any of the listed client versions.

## Special Features
- Support for joining online mode servers
- Support for joining on servers which have chat signing enabled from all listed client versions
- Supports transfer and cookies for <=1.20.4 clients on 1.20.5+ servers
- Allows joining Minecraft Realms with any supported client version
- Supports Simple Voice Chat mod

## Releases
### Executable Jar File
Build the executable JAR using the instructions above, or download the artifacts from a successful [ViaProxyPeaks build](https://github.com/Peaks2000/ViaProxyPeaks/actions/workflows/build.yml).

### Docker Image

After building the JAR, build and run a local image:

```sh
docker build -t viaproxypeaks .
docker run -it -v /path/to/run:/app/run -p 25568:25568 viaproxypeaks
```

Replace `/path/to/run` with the directory where you want to store the proxy configuration.

## Usage for Players (GUI)
![ViaProxy GUI](https://i.imgur.com/RaDWkbK.png)
1. Download the latest version from the [Releases section](#executable-jar-file)
2. Put the jar file into a folder (ViaProxy will generate config files and store some data there)
3. Run the jar file
4. Fill in the required fields like server address and version
5. If you want to join online mode servers, add your Minecraft account in the Accounts tab
6. Click on "Start"
7. Join with your Minecraft client on the displayed address
8. Have fun!

## Usage for Server owners (Config)
1. Download the latest version from the [Releases section](#executable-jar-file)
2. Put the jar file into a folder (ViaProxy will generate config files and store some data there)
3. Run the jar file (Using ``java -jar ViaProxy-whateverversion.jar config viaproxy.yml``)
4. ViaProxy now generates a config file called ``viaproxy.yml`` in the same folder and exits
5. Open the config file and configure the proxy (Most important options are at the top)
6. Start the proxy using the start command and test whether it works (Join using the server's public address and the bind port you configured)
7. Have fun!

## Usage for Server owners (CLI)
1. Download the latest version from the [Releases section](#executable-jar-file)
2. Put the jar file into a folder (ViaProxy will generate config files and store some data there)
3. Run the jar file (Using ``java -jar ViaProxy-whateverversion.jar cli --help``)
4. ViaProxy will print the CLI usage and exit
5. Configure the proxy and optionally put the finished start command into a script
6. Start the proxy using the start command and test whether it works (Join using the server's public address and the bind port you configured)
7. Have fun!

### Configuring the protocol translation
To change ViaProxy settings you can check out the ``viaproxy.yml`` config file. Most of the settings are configurable via the GUI.  
To change the protocol translation settings/features you can look into the ``ViaLoader`` folder.
You will find 5 config files there:
- viaversion.yml (ViaVersion)
- viabackwards.yml (ViaBackwards)
- viarewind.yml (ViaRewind)
- vialegacy.yml (ViaLegacy)
- viabedrock.yml (ViaBedrock)

### Developer Plugin API
ViaProxy has a plugin API which allows you to extend and modify the behavior of ViaProxy.  
Documentation for the plugin API can be found [here](https://github.com/ViaVersion/ViaProxy/wiki/Creating-plugins).  
A list of plugins can be found [here](https://github.com/ViaVersion/ViaProxy/wiki/Plugins).

## Contributing
Contributions in the form of pull requests are always welcome.
Please make sure to keep your code style consistent with the rest of the project and that your code is easily maintainable.
If you plan to make a large scale changes, please open an issue first or join my discord to discuss it.

### Translations
If you want to help translating ViaProxy you can do so on [Crowdin](https://crowdin.com/project/viaproxy).

## Contact
If you encounter any issues, please report them on the
[issue tracker](https://github.com/ViaVersion/ViaProxy/issues).  
If you just want to talk or need help using ViaProxy feel free to join the ViaVersion
[Discord](https://discord.gg/viaversion).
