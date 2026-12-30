# Naming Conventions

**Project:** Walkie Talkie — Kotlin Android App  
**Scope:** Source files, declarations, packages, Android resources, tests, build files, scripts and documentation

## 1. Purpose

This document defines consistent naming conventions for Kotlin/Android projects.

The goals are to make codebases easier to navigate, understand, maintain, test and extend. Names should communicate the responsibility of an element and should remain consistent across modules.

These conventions are based on official Kotlin and Android ecosystem practices. Where an ecosystem has an established convention, that convention takes precedence over a project preference.

## 2. General principles

1. Prefer clear, descriptive names over abbreviations.
2. Use the same name for the same concept throughout the project.
3. Avoid redundant prefixes when the package or module already provides the necessary context.
4. Do not encode implementation details in an abstraction's name unless those details are part of its intended identity.
5. Keep names stable when changing internal implementations.
6. Do not rename public APIs or widely used declarations solely for stylistic reasons without considering compatibility and migration impact.
7. Apply exceptions consistently and document them when they are not self-evident.

### 2.1 Rules and recommendations

- **Rule** means the convention should be followed unless a technical or compatibility constraint requires an exception.
- **Recommendation** means the convention is preferred, but context may justify another choice.

## 3. Kotlin source files and declarations

### 3.1 Source filenames

Use `PascalCase` for Kotlin source filenames.

As a general rule, a file containing one primary top-level declaration should have the same name as that declaration.

| Declaration | Filename example |
|---|---|
| Class `ChatManager` | `ChatManager.kt` |
| Interface `CommunicationApi` | `CommunicationApi.kt` |
| Object `MessageDispatcher` | `MessageDispatcher.kt` |
| Enum `ConnectionState` | `ConnectionState.kt` |
| Sealed interface `CommunicationEvent` | `CommunicationEvent.kt` |
| Data class `ChatMessage` | `ChatMessage.kt` |

For files containing several closely related top-level declarations, choose a descriptive `PascalCase` filename representing their shared responsibility. Do not create artificial files merely to force a one-declaration-per-file structure.

Files containing related top-level functions, properties or extension functions should also receive descriptive filenames.

### 3.2 Classes, interfaces, objects and types

Use `PascalCase`.

Examples:
- `ChatManager`
- `CommunicationApi`
- `WifiDirectManager`
- `ConnectionState`
- `MessageDispatcher`

Use names that describe the role or concept rather than an arbitrary implementation detail.

### 3.3 Functions, properties and variables

Use `lowerCamelCase`.

Examples:
- `sendMessage()`
- `currentDiscussion`
- `connectionState`
- `messageCount`

Boolean properties and functions should read naturally as predicates where practical:
- `isConnected`
- `hasPendingMessages`
- `canSendMessage()`

Apply `lowerCamelCase` to top-level, extension, and computed properties as well as member properties; properties holding objects with behaviour or declaring custom getters are generally not constants (§3.4).

### 3.4 Constants

Use `UPPER_SNAKE_CASE` for compile-time constants declared with `const val`.

Example:
```kotlin
const val MAX_RETRY_COUNT = 5
```

Kotlin conventions also recognise certain non-`const` properties as constants. In particular, top-level or object properties without custom getters that hold deeply immutable data should use `UPPER_SNAKE_CASE`.

Example:
```kotlin
object Configuration {
    val DEFAULT_TIMEOUT = Duration.ofSeconds(30)
}
```

Use `lowerCamelCase` for ordinary immutable properties declared with `val` that do not qualify as constants under these conventions.

Example:
```kotlin
val defaultRetryCount = 5
```

The distinction is based on the property's declaration and the characteristics of its value, not exclusively on whether it uses `const val`. Avoid hybrid forms that mix constant-style and property-style casing.

### 3.4.1 Enum entries

Use `UpperCamelCase` for enum entries, consistent with class naming (§3.2).

Example:
```kotlin
enum class ConnectionState {
    Connected,
    Disconnected,
    Connecting
}
```

Apply the acronym capitalization rules from §8 within enum entry names (e.g., `UpdateChatUI`, `PipeNA`, `RCUpdateUI`).

`UPPER_SNAKE_CASE` is a Java convention. It may be retained when migrating from Java or for wire-format compatibility with Java systems, as a documented exception (§14). Do not use `UPPER_SNAKE_CASE` for new Kotlin enums.

### 3.5 Type parameters

Use a single uppercase letter for simple generic roles where that is clear, such as `T`, `R`, `K` or `V`.

Use descriptive `PascalCase` names when they improve understanding, particularly when multiple type parameters have distinct responsibilities.

Examples:
- `T`
- `R`
- `K`
- `V`
- `Message`
- `Response`

### 3.6 Test declarations and files

Use `PascalCase` for test class filenames, normally ending in `Test`.

Examples:
- `ChatManagerTest.kt`
- `MessageDispatcherTest.kt`
- `WifiDirectManagerTest.kt`

Test function names should clearly describe the behaviour being tested. Follow the test framework's supported naming syntax and keep the style consistent within the project.

## 4. Prefixes and project identifiers

### 4.1 Project prefixes

A project-specific prefix (e.g., `WT`, `MyApp`, `Lib`) is not automatically required for every Kotlin class or filename.

Prefer names without a redundant project prefix when the package and module already identify the project context.

For example, consider:

| Existing name | Candidate name |
|---|---|
| `WTChat.kt` | `Chat.kt` |
| `WTWifiDirectManager.kt` | `WifiDirectManager.kt` |
| `WTMessageBus.kt` | `MessageBus.kt` |

These are examples for evaluation, not automatic rename instructions.

Retain a prefix when it provides meaningful disambiguation, is required by an external integration, or forms part of an established public API whose compatibility matters.

Before changing a prefix, check for:
- Name collisions within the same package or module.
- Similar declarations in API and implementation modules.
- Public API compatibility.
- Reflection, serialization, manifest or dependency-injection references.
- Generated code and external consumers.

## 5. Packages and Android application identifiers

Use lowercase package names, normally matching the directory structure.

Examples:
```text
walkie.talkie.chat
walkie.talkie.comm
walkie.talkie.runtime
walkie.talkie.wifidirect
```

Do not use hyphens, underscores or uppercase letters in Kotlin package names.

Use package names that describe the domain or responsibility. Avoid unnecessary nesting and avoid using package names merely to mirror implementation details that are likely to change.

Distinguish the following Android and Kotlin concepts:

- **Kotlin package name:** Identifies the namespace of Kotlin declarations. Use lowercase dot-separated segments.
- **Android namespace:** Configured for an Android module and used, among other things, for generated classes such as `R` and `BuildConfig`. Follow the Android Gradle Plugin's requirements and the project's established namespace structure.
- **Android application ID:** Identifies the installed application. It commonly uses reverse-domain notation and should be treated as an application identity, not as a Kotlin package naming rule.

These values may be related, but they serve different purposes and should not be assumed to be interchangeable. Changes to an application ID or namespace require separate impact analysis.

## 6. API and implementation naming

Names should communicate the role of a type without making consumers depend on a particular implementation.

- Use `Api` or another explicit suffix when it meaningfully distinguishes a contract from a concrete implementation and is consistent with the surrounding API.
- Use implementation-specific names when the implementation technology or mechanism is relevant to the type's identity.
- Avoid adding `Impl` mechanically to every implementation class.
- Do not use a concrete implementation's name for an abstraction intended to support multiple implementations.

Examples:
- `CommunicationApi` — contract.
- `WifiDirectCommunication` — a Wi-Fi Direct implementation.
- `TcpCommunication` — a TCP implementation.

The exact terminology should be consistent with the project's existing architecture and public API.

## 7. Android-specific naming

### 7.1 Android resources

Android resource filenames must use lowercase letters, digits and underscores, following Android resource naming requirements.

Use descriptive names and established resource prefixes where appropriate.

| Resource type | Example |
|---|---|
| Drawable | `ic_send_message.xml` |
| Layout | `activity_main.xml` |
| Menu | `main_menu.xml` |
| Navigation | `main_navigation.xml` |
| Values | `colors.xml`, `strings.xml`, `themes.xml` |
| XML configuration | `backup_rules.xml` |

Use resource qualifiers and directory conventions required by Android. Do not apply Kotlin `PascalCase` conventions to Android resource filenames.

### 7.2 Android components

Kotlin classes representing Android components still follow Kotlin type naming conventions.

Examples:
- `MainActivity`
- `ChatViewModel`
- `WifiDirectBroadcastReceiver`
- `MessageWorker`

Use the Android component role in the name when it helps distinguish the component's responsibility.

### 7.3 Compose UI declarations

Composable functions that emit UI generally use `PascalCase`, following Compose conventions for UI-emitting composables.

Examples:
- `ChatScreen()`
- `MessageList()`
- `ConnectionStatus()`

Composable functions that return values without emitting UI use `lowerCamelCase`.

Example:
```kotlin
@Composable
fun rememberConnectionState(): ConnectionState {
    // ...
}
```

Ordinary helper functions that do not emit UI also follow normal Kotlin function naming and use `lowerCamelCase`.

In summary:
- Composables emitting UI: `PascalCase`.
- Composables returning values without emitting UI: `lowerCamelCase`.
- Ordinary helper functions: `lowerCamelCase`.

## 8. Acronym capitalization

Follow the official Kotlin coding conventions for acronym capitalization:

| Acronym length | Style | Examples |
|---|---|---|
| **2 letters** | **ALL CAPS** | `ID`, `UI`, `IO`, `NA`, `OK`, `RC` |
| **3+ letters** | Word-style | `Html`, `Xml`, `Json`, `Wifi`, `Bluetooth`, `Prm`, `Cpu`, `Tcp`, `Http` |

Examples:
- `CommunicationApi`, not `CommunicationAPI` (3+ letters → word-style).
- `TcpCommunication`, not `TCPCommunication` (3+ letters → word-style).
- `WifiDirectManager`, not `WiFiDirectManager` (3+ letters → word-style).
- `httpClient`, not `HTTPClient` (3+ letters → word-style).
- `senderUid`, not `senderUID` (2-letter `ID` → ALL CAPS).
- `updateUI()`, not `updateUi()` (2-letter `UI` → ALL CAPS).
- `ioDispatcher`, not `ioDispatcher` (2-letter `IO` → ALL CAPS).
- `naValue`, not `naValue` (2-letter `NA` → ALL CAPS).

### 8.1 Enum entries

Per §3.4.1, enum entries use `UpperCamelCase`. Apply the acronym table above within enum entry names:

- `UpdateChatUI`, `UpdatePeersUI` (not `UpdateChatUi`/`UpdatePeersUi`)
- `PipeNA`, not `PipeNa`
- `ToPrmComm`, not `ToPRMComm` (`PRM` = 3 letters → `Prm`)
- `RCUpdateUI`, `RCCheckWifiDirectPermissions` (not `RcUpdateUi`/`RcCheckWifiDirectPermissions`)

### 8.2 Constants

Constants use `UPPER_SNAKE_CASE` per §3.4, which already applies ALL CAPS to all acronyms. No conflict.

### 8.3 External API / generated code

Follow an established external API, protocol, or generated-code convention when a name must match it exactly. This rule applies to project-authored Kotlin identifiers and filenames; it does not override names mandated by external tools, protocols or platforms.

## 9. Gradle and build files

Preserve established Gradle and Android build-system filenames.

Examples:
- `build.gradle.kts`
- `settings.gradle.kts`
- `gradle.properties`
- `libs.versions.toml`
- `gradle-wrapper.properties`
- `proguard-rules.pro`

Do not rename ecosystem-defined files to make them conform to a general project naming preference.

Gradle module directory names should be lowercase and descriptive. Preserve existing module names unless a separate module-renaming task has been explicitly planned.

## 10. Documentation files

Use descriptive filenames.

Recommended conventions:
- Standard repository documents retain their conventional uppercase names: `README.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `LICENSE`, `SECURITY.md`.
- Project engineering standards use lowercase kebab-case: `naming-conventions.md`, `architecture-conventions.md`.
- Working-session documents follow the naming and identification rules defined by the project's operational instructions.

Use headings inside Markdown documents to provide structure rather than encoding the entire document outline in the filename.

## 11. Scripts and miscellaneous files

For shell scripts and general-purpose project scripts, use lowercase kebab-case unless the relevant tool or platform requires another convention.

Examples:
- `generate-changelog.sh`
- `check-project.sh`

For configuration and metadata files, preserve the naming convention required by the tool that consumes them.

Do not rename hidden files or tool-specific files without first checking their expected names and references.

## 12. Consistency across modules

Apply these conventions consistently across all project modules, including:

- `talkie`
- `talkie-api`
- `talkie-runtime`
- `chat`
- `comm`
- `wifidirect`
- `util-api`
- `util`

The same concept should use the same terminology and naming pattern across modules, unless the distinction is intentional and meaningful.

Where API and implementation modules contain corresponding types, their names should make the relationship clear without creating collisions or ambiguity.

## 13. Renaming and migration requirements

Naming standardisation must be treated as a controlled refactoring, not as a blind text replacement.

Before renaming files or declarations:
1. Inventory the relevant files and declarations.
2. Identify the reason for each proposed rename.
3. Check package and module boundaries for collisions.
4. Search for all references, including imports, Gradle configuration, manifests, resource references, reflection, serialization and tests.
5. Identify public API and compatibility implications.
6. Present the proposed mapping for review.

After approval:
1. Rename files and declarations in coherent groups.
2. Update all affected references.
3. Preserve behaviour and unrelated changes.
4. Review the resulting diff.
5. Run builds and tests only when explicitly authorised under the project's operational instructions.

Do not combine naming-only changes with unrelated architectural or behavioural refactoring.

## 14. Exceptions

An exception is appropriate when required by:
- Kotlin, Android, Gradle or another tool's conventions.
- An external API, protocol, generated-code requirement or integration.
- Backward compatibility.
- A meaningful domain-specific distinction.

Exceptions should be narrow and consistent. Where an exception might otherwise appear accidental, document its reason.

### 14.1 Serialization-critical enums

When renaming `@Serializable` enum entries, the wire format (JSON/serialization string values) changes. A full protocol migration requires:
- Version negotiation between peers
- Custom `@SerialName` annotations to preserve original wire format
- Migration window where both old and new names are accepted
- Coordinated rollout across all device types

If mechanical renames are applied for naming consistency without protocol coordination, document the changed enums as exceptions. When a protocol migration is planned, either:
1. Add `@SerialName("OldName")` to preserve original wire format, or
2. Coordinate version negotiation across all device types before deploying new names.

## 15. Applying and maintaining this standard

This document is the project-wide reference for naming conventions.

When creating or modifying files, contributors and AI agents should consult the relevant sections before choosing names.

When a new file type or technology is introduced, determine its ecosystem convention and add the decision here if it affects the wider project.

Changes to this standard should be deliberate and should preserve consistency across the repository.