(ns ultima-verba.ai-flow-test
  (:require [midje.sweet :refer [fact =>]]
            [cheshire.core :as json]
            [ultima-verba.local-llm :as llm]
            [ultima-verba.state :as state]
            [ultima-verba.game :as game]
            [ultima-verba.room :as room]))

(def museum
  {:title "The Missing Painting"
   :description "A painting disappeared."
   :suspects ["Alex" "Mark" "Sara"]
   :locations ["Gallery" "Office" "Garden"]
   :publicInfo ["Three visitors arrived." "It was late." "It was raining."]
   :publicClues ["Broken glass" "Wet shoes" "Open window"]
   :privateClues ["A key" "A glove" "A letter" "A ticket" "A photo"]
   :events ["enter the gallery" "open the office door"]
   :explanation "Alex stole the painting from the gallery."})

(fact "Two players solve an AI case"
      (state/reset-state!)
      (let [code (with-redefs [llm/complete
                               (fn [_ _ _] (json/generate-string museum))]
                   (state/create-ai-room! "Mina"))]

        (:host (state/get-room code)) => "Mina"
        (state/join-room! code "Ana") => true
        (state/start-game! code "Mina") => true

        (let [r (state/get-room code)]
          (:phase r) => :investigation
          (:title (:case r)) => "The Missing Painting"
          (:clues (game/get-private-card r "Mina"))
          => ["A key" "A letter" "A photo"]

          (:clues (game/get-private-card r "Ana"))
          => ["A glove" "A ticket"]

          (contains? (room/get-public-case r) :solution) => false)

        (with-redefs [llm/complete
                      (fn [_ _ _]
                        (json/generate-string {:clue "A fingerprint"}))]
          (state/investigate! code "Mina" "Inspect the frame")
          => "A fingerprint")

        (room/visible-clues (state/get-room code))
        => ["Broken glass" "A fingerprint"]

        (game/current-player (state/get-room code)) => "Ana"

        (state/play-turn! code "Ana" "I found a glove") => true

        (dotimes [_ 4]
          (state/skip-turn! code))

        (:phase (state/get-room code)) => :contradictions

        (let [[[a b] [c _]]
              (get-in (state/get-room code) [:case :contradictions])]

          (state/mark-contradiction! code "Mina" a b) => true
          (state/mark-contradiction! code "Mina" b a) => false
          (state/mark-contradiction! code "Ana" a c) => true)

        (state/next-phase! code "Mina") => true

        (:phase (state/get-room code)) => :answers

        (state/send-answers! code "Mina"
                             {:culprit "Alex"
                              :location "Gallery"}) => true

        (state/get-results code) => nil

        (state/send-answers! code "Ana"
                             {:culprit "Mark"
                              :location "Gallery"}) => true

        (let [results (state/get-results code)]
          (:status (state/get-room code)) => :finished

          (:solution results)
          => {:culprit "Alex" :location "Gallery"}

          (mapv :name (:ranking results))
          => ["Mina" "Ana"]

          (mapv :score (:ranking results))
          => [60 15]))

      (state/reset-state!))