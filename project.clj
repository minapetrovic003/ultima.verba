(defproject ultima-verba "0.1.0-SNAPSHOT"
  :description "A multiplayer detective game"
  :dependencies [[org.clojure/clojure "1.12.2"]
                 [org.clojure/core.async "1.6.681"]
                 [de.kherud/llama "4.2.0"]
                 [cheshire "5.13.0"]
                 [ring "1.12.2"]
                 [metosin/reitit-ring "0.7.2"]]
  :main ultima-verba.core
  :profiles {:dev {:dependencies [[midje "1.10.10"]
                                  [criterium "0.4.6"]]
                   :plugins [[lein-midje "3.2.1"]]}}
  :repl-options {:init-ns ultima-verba.core})
