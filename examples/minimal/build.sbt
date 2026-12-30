import org.scalajs.linker.interface.ModuleSplitStyle
import org.scalajs.jsenv.nodejs.NodeJSEnv

ThisBuild / scalaVersion := "3.3.8"

lazy val commonSettings = Seq(
  scalacOptions ++= Seq("-deprecation", "-feature", "-unchecked"),
  scalaJSLinkerConfig ~= { _.withModuleKind(ModuleKind.ESModule) },
  libraryDependencies += "io.github.montereylangit" %%% "hx4s-react" % hx4sVersion
)

// Island props shared by server and client. Depends on neither
lazy val shared = project
  .enablePlugins(ScalaJSPlugin)
  .settings(commonSettings)

// @route handlers and SSR. Links the client's islands for SSR through a runtime-only dependency, so server code cannot reference their implementation
lazy val server = project
  .enablePlugins(ScalaJSPlugin, Hx4sPlugin)
  .dependsOn(shared, client % "runtime->compile")
  .settings(commonSettings)
  .settings(
    hx4sClientProject := client,
    hx4sLinkClientInServer := true,
    libraryDependencies += "org.scalameta" %%% "munit" % "1.0.0" % Test,
    // Resolve hono/jsx inside HonoX with hx4s-vite's loader
    Test / jsEnv := new NodeJSEnv(NodeJSEnv.Config().withArgs(List("--import", "hx4s-vite/node-register")))
  )

// Islands shipped to the browser. Does not depend on the server
lazy val client = project
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(shared)
  .settings(commonSettings)
  .settings(
    scalaJSLinkerConfig ~= { _.withModuleSplitStyle(ModuleSplitStyle.SmallModulesFor(List("example.client"))) }
  )
