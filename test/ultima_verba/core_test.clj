(ns ultima-verba.core-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.core :as core]
            [ultima-verba.server :as server]))

(fact "App start the game on port 3000"
      (let [port (atom nil)]
        (with-redefs [server/start-server (fn [p] (reset! port p))]
          (core/-main)
          @port => 3000)))