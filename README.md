# Souhi-NK

[![Build](https://github.com/souhiac/souhi-nk/actions/workflows/build.yml/badge.svg)](https://github.com/souhiac/souhi-nk/actions/workflows/build.yml)

Souhi-NK 0.1.0 implements the Souhi backend protocol for the Nukkit family.
Install one variant with the matching Transport plugin. PowerNukkitX has its own
[SouhiPNX](https://github.com/souhiac/souhi-pnx) companion and requires a different API.

| Server exercised locally | Build target | Companion | Matching Transport | Result |
| --- | --- | --- | --- | --- |
| Cloudburst Nukkit `b8ab239`, 2259 | `nk` | `souhi-nk.jar` | [Transport-NK](https://github.com/souhiac/transport-nk/tree/8c286e2b96553c95a2c62cfa4d7d288f67091ce1) with `TransportInterface.registerPackets` | Spawn, actions, cancellation, resync and world switch passed |
| Lumi 1.6.10 `915d272`, 2225 | `lumi` | `souhi-nk-lumi.jar` | [Transport-Lumi](https://github.com/souhiac/transport-lumi/tree/1857c12c4eb5f2adc7cd84e2b692a5188fde0eaf) | Same session checks passed |
| Nukkit-MOT 1.26.60-R1 and the 2259 snapshot | `mot` | `souhi-nk-mot.jar` | [Transport-NK-MOT](https://github.com/souhiac/transport-nk-mot/tree/418ebbe2422091676c3e5df1b17b355932d0880c) | Experimental. Codec tests and plugin enablement passed. A second Bedrock encryption handshake blocks player login. |

The tests use disposable local worlds and an authenticated Transport test peer.
They do not certify a complete retail-client session through WaterdogPE.

## Installation

1. Configure WaterdogPE with Souhi and [Transport-WD](https://github.com/souhiac/transport-wd). Use the TCP server type and
   the same Bedrock protocol on both sides. Use Zlib. Keep Xbox authentication
   at the proxy and restrict the backend listener to that proxy.
2. Follow the selected Transport plugin's configuration instructions. Keep its
   shared key out of source control. For classic Nukkit, use the Transport JAR
   from [Transport-NK 1.1.0](https://github.com/souhiac/transport-nk/releases/tag/v1.1.0). Earlier releases lack the extension API.
3. Put the matching pair of JARs in the backend's `plugins` directory and restart.
   Check the protocol logged by Souhi-NK. Never install two variants together.
4. Check a normal player's hotbar, a cancelled interaction, and a transfer between
   worlds before enabling the pair on a live server. Confirm staff permissions
   separately. Restart to replace JARs. The multiversion packet registries retain
   registrations across plugin reloads.

## Build

The [build workflow](.github/workflows/build.yml) pins each Transport revision and
uploads one companion JAR per target. It builds Transport from source and resolves
the same server API classpath for the companion. The Lumi runtime is verified
against its release checksum. The MOT artifact is for development only.

To reproduce the classic Nukkit build in PowerShell, install JDK 17 for
Transport-NK and JDK 21 for this companion. Use Java 21 for the commands below.

```powershell
git clone https://github.com/souhiac/transport-nk.git upstream
git -C upstream checkout --detach 8c286e2b96553c95a2c62cfa4d7d288f67091ce1
.\upstream\gradlew.bat -p upstream --no-daemon -I "$PWD\ci\transport.init.gradle" souhiInputs
.\build.ps1 -Platform nk -TransportInputs .\upstream\build\souhi-inputs.txt
```

### Using local JARs

Use JDK 21, PowerShell and your installed server and Transport JARs. The script
compiles against those files, runs the wire fixtures and writes to `build/`.

```powershell
.\build.ps1 -Platform nk -ServerJar .\nukkit.jar -TransportJar .\transport-nk-1.1.0.jar
.\build.ps1 -Platform lumi -ServerJar .\Lumi-1.6.10.jar -TransportJar .\transport-lumi-1.0.0.jar
.\build.ps1 -Platform mot -ServerJar .\nukkit-mot.jar -TransportJar .\transport-nk-mot-1.0.1-beta.1.jar
```

With a development server JAR, pass its runtime classpath via
`-ServerClassPath`. On Windows, separate entries with a semicolon. The archive
contains the plugin and its descriptor only.

## Behaviour and limits

- Only backed Transport player sessions can join the bridge. On classic Nukkit,
  the additional packet IDs are scoped to that listener. Lumi and MOT register
  four inbound IDs for their current protocol and ignore other player sessions.
- All eight packet IDs share byte fixtures with the PM and PNX companions.
  Native inventory transactions and player event handlers decide the outcome.
  A selected hotbar slot is acknowledged as `APPLIED`. A native dispatch is
  `PROCESSED`. A cancelled receive event is `REJECTED`. Unsupported offhand
  actions are rejected and inventory state is refreshed.
- The backend publishes permissions at join and rechecks them every ten ticks.
  The permissions in `plugin.yml` default to operators. Only changes are sent.
- An actual change of level starts a new epoch. Until the matching ready
  exchange completes, actions are stale. A stalled exchange expires after
  20 seconds. State and inventory precede the confirmation.
- Block recovery reads watched, loaded terrain within 64 blocks. Column
  recovery is limited to four requested columns within four chunks of the
  player on each horizontal axis. A resync never requests a missing world.
