ThisBuild / scalaVersion := "3.3.8"

// Scala.js, scalajs-react and hx4s-react are replaced with stubs so that this test needs no Scala.js linker
lazy val stubs = project

lazy val client = project.dependsOn(stubs)

// The recommended setup: the client is linked but not visible to the compiler
lazy val server = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(stubs, client % "runtime->compile")
  .settings(hx4sClientProject := client, hx4sLinkClientInServer := true)

// A runtime-only dependency of another project does not link the client (forbidden)
lazy val middle = project.dependsOn(client % "runtime->compile")
lazy val dependsOnMiddle = project.dependsOn(middle)
lazy val transitive = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(middle)
  .settings(hx4sClientProject := client, hx4sLinkClientInServer := true)

// Runtime-only dependencies stay out of the linked classpath by default
lazy val defaultLink = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(client % "runtime->compile")

// A runtime-only dependency on hx4sClientProject without the setting (forbidden)
lazy val withoutSetting = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(client % "runtime->compile")
  .settings(hx4sClientProject := client)

// The client is visible to the compiler (forbidden)
lazy val compileScope = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(client)
  .settings(hx4sClientProject := client, hx4sLinkClientInServer := true)

// The client is also visible to the compiler through another project (forbidden)
lazy val exposing = project.dependsOn(client)
lazy val indirectCompile = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(client % "runtime->compile", exposing)
  .settings(hx4sClientProject := client, hx4sLinkClientInServer := true)

// The client is not linked (forbidden). Test-only dependencies do not count
lazy val notLinked = project
  .enablePlugins(Hx4sPlugin)
  .dependsOn(client % "test")
  .settings(hx4sClientProject := client, hx4sLinkClientInServer := true)

lazy val noClient = project
  .enablePlugins(Hx4sPlugin)
  .settings(hx4sLinkClientInServer := true)

// The client depends on the server (forbidden even at runtime)
lazy val client2: Project = project.dependsOn(server2 % "runtime->compile")
lazy val server2: Project = project
  .enablePlugins(Hx4sPlugin)
  .settings(hx4sClientProject := client2)

def failureMessage(result: Result[_]): String = result match {
  case Inc(incomplete) => Incomplete.allExceptions(incomplete).map(_.getMessage).mkString("\n")
  case Value(_) => sys.error("the task should fail")
}

val checkClasspath = taskKey[Unit]("Checks that the client is on the linked classpath only with the setting, and never on the compiler's")

checkClasspath := {
  val classes = (client / Compile / classDirectory).value
  assert((server / Compile / fullClasspath).value.map(_.data).contains(classes), "the client is linked")
  assert(!(server / Compile / dependencyClasspath).value.map(_.data).contains(classes), "the compiler does not see the client")
  assert(!(dependsOnMiddle / Runtime / fullClasspath).value.map(_.data).contains(classes), "a runtime-only dependency is not transitive")
  assert(!(defaultLink / Compile / fullClasspath).value.map(_.data).contains(classes), "the default keeps separate links")
}

val checkMessages = taskKey[Unit]("Checks the messages of forbidden dependencies")

checkMessages := {
  def check(message: String, expected: String): Unit = assert(message.contains(expected), message)
  check(failureMessage((withoutSetting / hx4sCheckDependencies).result.value),
    "the server project withoutSetting must not depend on the client project client (withoutSetting -> client)")
  check(failureMessage((compileScope / hx4sCheckDependencies).result.value),
    "the client project client must not be visible when compiling the server project compileScope (compileScope -> client)")
  check(failureMessage((notLinked / hx4sCheckDependencies).result.value),
    "the server project notLinked does not directly depend on the client project client")
  check(failureMessage((transitive / hx4sCheckDependencies).result.value),
    "the server project transitive does not directly depend on the client project client")
  check(failureMessage((indirectCompile / hx4sCheckDependencies).result.value),
    "must not be visible when compiling the server project indirectCompile (indirectCompile -> exposing -> client)")
  check(failureMessage((noClient / hx4sCheckDependencies).result.value), "hx4sLinkClientInServer of noClient needs hx4sClientProject")
  check(failureMessage((server2 / hx4sCheckDependencies).result.value),
    "the client project client2 must not depend on the server project server2 (client2 -> server2)")
}
