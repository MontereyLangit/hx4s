// JVM stand-ins for the types that the generated IslandComponents refers to
package scala.scalajs.js {
  trait Object
  package annotation {
    class JSExportTopLevel(name: String, moduleID: String) extends scala.annotation.StaticAnnotation
  }
}

package japgolly.scalajs.react {
  package facade {
    object React {
      trait ComponentType[P]
    }
  }
  package vdom {
    final case class VdomElement(component: Any, props: Any, name: String)
  }
}

package hx4s {
  package annotation {
    class islands[P](filePath: String) extends scala.annotation.StaticAnnotation
  }
  package react {
    final case class IslandExport[P](label: String) extends japgolly.scalajs.react.facade.React.ComponentType[P]
    object Island {
      def apply[P](component: japgolly.scalajs.react.facade.React.ComponentType[P], props: P, name: String): japgolly.scalajs.react.vdom.VdomElement =
        japgolly.scalajs.react.vdom.VdomElement(component, props, name)
    }
  }
}

package app.shared {
  final case class CounterProps(start: Int)
}
