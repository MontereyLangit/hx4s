package app

import app.shared.CounterProps
import hx4s.annotation.islands
import hx4s.react.IslandExport

import scala.scalajs.js.annotation.JSExportTopLevel

object ClientMain {
  @islands[app.shared.CounterProps]("counter")
  @JSExportTopLevel("CounterJs", "client")
  def counter(): IslandExport[CounterProps] = IslandExport("from the client")
}
