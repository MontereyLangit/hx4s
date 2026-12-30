package hx4s.sbt

import sbt.{ClasspathDep, ProjectRef}

import scala.annotation.tailrec

/** Checks forbidden transitive project dependencies using compile- and runtime-scoped classpath edges. */
private[sbt] object DependencyCheck {

  /**
    * Reports forbidden paths between the client and the servers. An absent client is reported only when `linkClientInServer` needs one.
    *
    * A path from the client to any server is always forbidden. By default, so is a path from the current server to the client.
    * With `linkClientInServer`, the server must depend on the client directly, and no path may make the client visible to the server's compiler.
    * A runtime-only dependency of another project is not enough, because `dependsOn(other)` takes only the compile scope of that project.
    */
  def problems(server: ProjectRef, client: Option[ProjectRef], servers: Set[ProjectRef],
               graph: Map[ProjectRef, Seq[ClasspathDep[ProjectRef]]], linkClientInServer: Boolean): List[String] = client match {
    case None if linkClientInServer =>
      List(s"hx4s: hx4sLinkClientInServer of ${server.project} needs hx4sClientProject")
    case None => Nil
    case Some(clientRef) =>
      val toServer = servers.toList.sortBy(_.project).flatMap(target => path(clientRef, target, graph, linked).map { route =>
        s"hx4s: the client project ${clientRef.project} must not depend on the server project ${target.project} (${render(route)}). Put types shared by both, such as island props, in a project that neither depends on the other"
      })
      val runtimeOnly = s"""Use dependsOn(${clientRef.project} % "runtime->compile")"""
      val toClient =
        if (!linkClientInServer) path(server, clientRef, graph, linked).map { route =>
          s"hx4s: the server project ${server.project} must not depend on the client project ${clientRef.project} (${render(route)}). The server reads client islands only through the virtual module"
        }
        else if (!graph.getOrElse(server, Nil).exists(dep => dep.project == clientRef && linked(dep.configuration)))
          Some(s"hx4s: hx4sLinkClientInServer is true, but the server project ${server.project} does not directly depend on the client project ${clientRef.project}. $runtimeOnly")
        else path(server, clientRef, graph, compileVisible).map { route =>
          s"hx4s: the client project ${clientRef.project} must not be visible when compiling the server project ${server.project} (${render(route)}). $runtimeOnly"
        }
      toServer ++ toClient
  }

  private def render(route: List[ProjectRef]): String = route.map(_.project).mkString(" -> ")

  /** Returns the shortest path of edges accepted by `eligible`, including both endpoints, or `None` for identical or unreachable endpoints. */
  def path(from: ProjectRef, to: ProjectRef, graph: Map[ProjectRef, Seq[ClasspathDep[ProjectRef]]],
           eligible: Option[String] => Boolean): Option[List[ProjectRef]] = {
    @tailrec
    def search(queue: List[List[ProjectRef]], seen: Set[ProjectRef]): Option[List[ProjectRef]] = queue match {
      case Nil => None
      case route :: rest =>
        val next = graph.getOrElse(route.head, Nil).filter(dep => eligible(dep.configuration)).map(_.project).filterNot(seen)
        next.find(_ == to) match {
          case Some(found) => Some((found :: route).reverse)
          case None => search(rest ++ next.distinct.map(_ :: route), seen ++ next)
        }
    }
    if (from == to) None else search(List(List(from)), Set(from))
  }

  /** Checks whether a `dependsOn` mapping puts the dependency on the server's linked output: a `compile`, `runtime` or empty source scope. */
  def linked(configuration: Option[String]): Boolean = hasSourceScope(configuration, Set("compile", "runtime", ""))

  /** Checks whether a `dependsOn` mapping makes the dependency visible to the compiler: a `compile` or empty source scope. */
  def compileVisible(configuration: Option[String]): Boolean = hasSourceScope(configuration, Set("compile", ""))

  /** Checks the source scopes of a mapping. An absent mapping means `compile`. */
  private def hasSourceScope(configuration: Option[String], scopes: Set[String]): Boolean =
    configuration.forall(_.split(";").exists { mapping =>
      scopes(mapping.split("->").headOption.getOrElse("").trim)
    })
}
