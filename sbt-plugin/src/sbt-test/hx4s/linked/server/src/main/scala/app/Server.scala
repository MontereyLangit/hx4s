package app

import app.shared.CounterProps
import hx4s.generated.IslandComponents

object Server {
  def main(args: Array[String]): Unit = {
    val element = IslandComponents.CounterJs(CounterProps(3))
    assert(element.toString == "VdomElement(IslandExport(from the client),CounterProps(3),/app/islands/counter.tsx)", element)
  }
}
