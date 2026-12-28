(ns ultima-verba.core
  (:require [ultima-verba.server :as server])
  (:gen-class))

(defn -main [& _]
  (server/-main))