# ADR 0008: Link the client into the server for SSR through a runtime-only dependency

- Status: Proposed (2026-12-30)
- Related: [ADR 0006](0006-one-way-dependency-and-local-publish.md), [module-boundaries.md](../module-boundaries.md) chapter 2, [build-configuration.md](../../build-configuration.md#linking-the-client-into-the-server)

## Context

Server and client were split into two sbt projects and two links to keep server code out of the browser bundle. SSR also renders islands, so the server bundle imports both link outputs and contains two copies of the Scala runtime.
Only the browser link has to be separate. The islands are public code, so linking them into the server leaks nothing.

## Decision

- `hx4sLinkClientInServer := true` links the client into the server's `Compile` output. The server declares `dependsOn(client % "runtime->compile")`
- sbt-scalajs links `Compile / fullClasspath`, which has no runtime-only dependencies, so the plugin replaces it with `Runtime / fullClasspath`. The compiler reads `dependencyClasspath`, so server code still can't refer to the client
- `hx4sCheckDependencies` requires a direct dependency and rejects any path visible to the compiler. client → server stays forbidden in every setup
- The browser bundle is still linked from the client alone
- `IslandComponents` refers to the annotated Scala definitions instead of importing `scalajs:<module>.js`. It is compiled in the hidden configuration `hx4s-islands`, whose classpath has the client. The server's classpath gets only the compiled classes
- `ssrLink: "server"` in `hx4s-vite` stops linking the client in the server build
- This is the recommended setup and `examples/minimal` uses it. The default stays `false` / `"client"`, because existing builds don't have the dependency

## Why not keep the virtual modules

The first version only combined the links and kept the JavaScript imports in `IslandComponents`. The Scala.js linker does not know that `scalajs:<module>.js` points back to its own output, so the output could contain an import cycle:
an island module loads a shared module, which imports the island. The Worker then failed on startup with `TypeError: (intermediate value).initClass is not a function`.

It depended on unrelated code. `ModuleSplitter.publicModuleDependencies` of the linker (read in 1.22.0) makes every public module depend on every class with a static initializer, which the compiler emits for `@JSExportTopLevel val` / `var` and `@EnableReflectiveInstantiation`.
If such a class reaches `IslandComponents`, so does every island. An application failed this way in two cases:

- The test link output, because munit suites are instantiated reflectively and some of them render pages
- The production link output, after adding one `@JSExportTopLevel val` that reaches a page

A build-time check could only report the cycle. With direct references the linker sees the whole graph and never emits one. The same application starts and passes its tests in both cases, and with a `val` that renders an island while the module loads.

## Alternatives

| Alternative | Reason not adopted |
| --- | --- |
| One link for the browser too | Server code would reach the browser output |
| Keep the virtual modules and check for cycles | Ordinary Scala code could still break the build |
| A registry that the client fills at startup | Works only after initialization, so a `val` that renders an island while the module loads would fail |
| A separate sbt project for `IslandComponents` | Works the same way, but every application would have to declare the project |
| Make the combined link the default | Existing builds would fail until they add the dependency |
