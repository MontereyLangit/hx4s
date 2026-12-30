package hx4s.codegen

/** Renders generated TypeScript files and the Scala SSR API from scanned entries. */
object AppFileRenderer {
  /** Aliases for imported names, so that export names do not collide with identifiers in generated code (createRoute, POST, etc.). */
  private val CreateRoute = "__hx4s_createRoute"
  private val HandlerPrefix = "__hx4s_handler_"
  private val IslandLocal = "__hx4s_island"

  private def lines(values: List[String]): String = values.mkString("", "\n", "\n")

  /** A double-quoted string literal with the same value in both TS and Scala. */
  private[codegen] def quote(text: String): String = {
    val escaped = text.flatMap {
      case '"' => "\\\""
      case '\\' => "\\\\"
      case c if c < ' ' || c == '\u007f' || c == '\u2028' || c == '\u2029' => f"\\u${c.toInt}%04x"
      case c => c.toString
    }
    s"\"$escaped\""
  }

  /** Renders TypeScript that wraps Scala.js handlers with `createRoute`. `GET` is the default export and other methods are named exports. */
  def route(entry: RouteEntry, config: CodegenConfig): String = {
    val module = config.virtualModule(config.serverModule)
    val handlers = entry.sortedHandlers
    val exportLines = handlers.map { handler =>
      val call = s"$CreateRoute((c) => $HandlerPrefix${handler.exportName}(c));"
      if (handler.method == HttpMethod.GET) s"export default $call"
      else s"export const ${handler.method} = $call"
    }
    val imports = handlers.map(_.exportName).distinct.map(name => s"$name as $HandlerPrefix$name").mkString(", ")
    lines(config.banner ++ List(
      s"""import { createRoute as $CreateRoute } from "honox/factory";""",
      s"// @ts-expect-error $module is a virtual module (see vite.config.ts).",
      s"import { $imports } from ${quote(module)};",
      ""
    ) ++ exportLines)
  }

  /** Renders a TypeScript default export for HonoX discovery, invoking the client export first if it is a factory. */
  def island(entry: IslandEntry, config: CodegenConfig): String = {
    val module = s"${config.virtualModulePrefix}${entry.sourceModule}"
    val component = if (entry.factory) s"$IslandLocal()" else IslandLocal
    lines(config.banner ++ List(
      s"// @ts-expect-error $module is a virtual module resolved by @scala-js/vite-plugin-scalajs (no .d.ts).",
      s"import { ${entry.exportedName} as $IslandLocal } from ${quote(module)};",
      s"export default $component;"
    ))
  }

  /**
   * Renders a Scala object with one typed SSR method per island, ordered by file path. Factory results are cached lazily.
   *
   * With `directIslands`, the methods refer to the annotated Scala members, so the Scala.js linker sees the dependency on the client.
   * Otherwise they import the JavaScript modules of a separately linked client.
   */
  def islandComponents(entries: List[IslandEntry], config: CodegenConfig): String = {
    val sorted = entries.sortBy(_.filePath)
    val header = lines(config.banner :+ s"package ${config.scalaPackage}")
    if (sorted.isEmpty) s"$header\nobject ${config.scalaObject} {}\n"
    else if (config.directIslands) s"$header\n${directComponents(sorted, config)}"
    else {
      val imports =
        """
          |import japgolly.scalajs.react.facade.{HasMutableDisplayName, React}
          |import scala.scalajs.js
          |import scala.scalajs.js.annotation.JSImport
          |""".stripMargin
      val components = sorted.zipWithIndex.map { case (entry, index) =>
        val function = s"js.Function1[${props(entry)}, React.Node]"
        val (parent, mixin, apply) =
          if (entry.factory) {
            val component = s"$function & HasMutableDisplayName"
            (s"js.Function0[$component]", "", s"def apply(): $component = js.native")
          } else (function, " with HasMutableDisplayName", s"def apply(props: ${props(entry)}): React.Node = js.native")
        s"""
           |@js.native
           |@JSImport(${quote(s"${config.virtualModulePrefix}${entry.sourceModule}")}, ${quote(entry.exportedName)})
           |private object IslandComponent$index extends $parent$mixin {
           |  $apply
           |}
           |""".stripMargin
      }.mkString
      val factories = sorted.zipWithIndex.collect { case (entry, index) if entry.factory =>
        s"  lazy val component$index = _root_.${config.scalaPackage}.IslandComponent$index()"
      }
      val cacheName = s"${config.scalaObject}FactoryCache"
      val cache = if (factories.isEmpty) "" else
        s"\nprivate object $cacheName {\n${factories.mkString("\n")}\n}\n"
      val methods = sorted.zipWithIndex.map { case (entry, index) =>
        val imported = s"_root_.${config.scalaPackage}.IslandComponent$index"
        method(entry, if (entry.factory) s"_root_.${config.scalaPackage}.$cacheName.component$index" else imported, config)
      }.mkString
      s"$header$imports$components$cache\nobject ${config.scalaObject} {\n$methods}\n"
    }
  }

  private def props(entry: IslandEntry): String = entry.propsType.getOrElse("_root_.scala.scalajs.js.Object")

  private def method(entry: IslandEntry, component: String, config: CodegenConfig): String =
    s"""  def `${entry.exportedName}`(props: ${props(entry)}): _root_.japgolly.scalajs.react.vdom.VdomElement = {
       |    _root_.${config.islandBridge}($component, props, ${quote(s"${config.islandIdPrefix}${entry.filePath}")})
       |  }
       |
       |""".stripMargin

  /** The type ascription on factories lets the compiler compare the props type with the island's definition. */
  private def directComponents(entries: List[IslandEntry], config: CodegenConfig): String = {
    val cacheName = s"${config.scalaObject}Cache"
    val components = entries.zipWithIndex.flatMap { case (entry, index) => entry.scalaPath.map { path =>
      val component = if (entry.factory) s"($path(): _root_.${config.islandExportType}[${props(entry)}])" else path
      s"  lazy val component$index = $component.asInstanceOf[_root_.japgolly.scalajs.react.facade.React.ComponentType[${props(entry)}]]\n"
    } }.mkString
    val methods = entries.zipWithIndex.map { case (entry, index) =>
      method(entry, s"_root_.${config.scalaPackage}.$cacheName.component$index", config)
    }.mkString
    s"private object $cacheName {\n$components}\n\nobject ${config.scalaObject} {\n$methods}\n"
  }
}
