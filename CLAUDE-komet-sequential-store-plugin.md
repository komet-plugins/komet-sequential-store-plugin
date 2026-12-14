# komet-sequential-store-plugin — Project Notes

<!-- Migrated from CLAUDE.md by ws:scaffold-init.
     This file is for hand-authored, project-specific information.
     Commit this file to git. -->

# komet-sequential-store-plugin

The sequential (32-bit) spined-array store as a Komet plugin. It left tinkar-core under
IKE-Network/ike-issues#1313: the module `dev.ikm.tinkar.provider.spinedarray` (once
`tinkar-core/provider/data-spinedarray-provider`) with the spined maps it kept its data in (once
tinkar-core's `collection` module, now the unexported `...spinedarray.collection` packages).

The 64-bit spined array (`data-spinedarray64-provider` in tinkar-core) carries the memory-only and
persistent roles. This store remains so a store on disk can be opened, to migrate it; once no
store needs it, the plugin is dropped. Design and plan: `~/ike-dev/notes/2026-10-21-memory-only-store-switch.adoc`,
section "Moving the sequential store into an external plugin".

## Key Facts

- GroupId: `network.ike.komet`; version `1-SNAPSHOT`; ike-parent 206; komet-bom for tinkar versions
- Controllers: "Open SpinedArrayStore", "New SpinedArrayStore", and "Load Ephemeral Store"
  (retired, hidden by Komet's chooser; kept for the store's own tests)
- The module keeps its tinkar-core name: `dev.ikm.tinkar.common` exports
  `dev.ikm.tinkar.common.service.internal` to it by name
- Komet stages the jar into its runtime `plugins/` layer (komet-desktop `pom.xml`, beside
  rocks-kb-engine). ike-knowledge-provider and tinkar-service take it at runtime scope, for the
  published `reasoned-sa` stores
- Tests run on the class path (ike-parent's `useModulePath=false`); the `*IT` suites load the IKE
  starter set from `target/data`

## Build

Inside a workspace, build from the workspace root: `./mvnw -pl komet-sequential-store-plugin ...`
there, not from this directory (IKE-Network/ike-issues#1265).
