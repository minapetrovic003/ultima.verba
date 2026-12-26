(ns ultima-verba.turn-timer-test
  (:require [midje.sweet :refer [fact =>]]
            [clojure.core.async :refer [alts!! timeout]]
            [ultima-verba.turn-timer :as timer]
            [ultima-verba.state :as state]
            [ultima-verba.game :as game]))

(defn started-room []
  (state/reset-state!)
  (let [code (state/create-room! "Alex" 1)]
    (state/join-room! code "Ana")
    (state/start-game! code "Alex")
    code))

(defn wait-for [loop-chan]
  (first (alts!! [loop-chan (timeout 3000)])))

(fact "A room is in investigation only while the game is playing"
      (timer/still-investigating? {:status :playing :phase :investigation}) => true
      (timer/still-investigating? {:status :playing :phase :contradictions}) => false
      (timer/still-investigating? {:status :waiting}) => false
      (timer/still-investigating? nil) => false)

(fact "Moves from the channel are played in order"
      (let [code (started-room)
            moves (timer/make-moves)]
        (timer/send-move! moves "Alex" "I saw the necklace.")
        (timer/send-move! moves "Ana" "The window was open.")
        (timer/send-move! moves "Alex" "A guest left early.")
        (timer/stop-moves! moves)
        (wait-for (timer/start-turn-loop code moves 1000)) => :stopped
        (map :player (:statements (state/get-room code))) => ["Alex" "Ana" "Alex"]
        (game/current-player (state/get-room code)) => "Ana"))

(fact "A move from a player who is not on turn is ignored"
      (let [code (started-room)
            moves (timer/make-moves)]
        (timer/send-move! moves "Ana" "Not my turn")
        (timer/stop-moves! moves)
        (wait-for (timer/start-turn-loop code moves 1000)) => :stopped
        (count (:statements (state/get-room code))) => 0
        (game/current-player (state/get-room code)) => "Alex"))

(fact "When nobody plays, the turn is skipped after the time is up"
      (let [code (started-room)
            moves (timer/make-moves)]
        (wait-for (timer/start-turn-loop code moves 10)) => :finished
        (:phase (state/get-room code)) => :contradictions
        (count (:statements (state/get-room code))) => 0))

(fact "The loop stops right away if the game is not started"
      (state/reset-state!)
      (let [code (state/create-room! "Alex" 1)
            moves (timer/make-moves)]
        (wait-for (timer/start-turn-loop code moves 1000)) => :finished))


(fact "Investigation pauses the clock and gives the next player a new turn"
  (let [code (started-room)
        moves (timer/make-moves)
        reply (promise)
        paused (promise)]
    (with-redefs [state/investigate!
                  (fn [code name action]
                    (deliver paused (timer/time-left code))
                    (state/skip-turn! code)
                    "A key")]
      (clojure.core.async/>!! moves {:player "Alex" :action "Search" :reply reply})
      (timer/stop-moves! moves)
      (wait-for (timer/start-turn-loop code moves 1000)) => :stopped
      (deref paused 100 nil) => :paused
      (deref reply 100 nil) => "A key"
      (game/current-player (state/get-room code)) => "Ana"
      (timer/time-left code) => nil)))

(fact "Failed investigation keeps the same player"
  (let [code (started-room)
        moves (timer/make-moves)
        reply (promise)]
    (with-redefs [state/investigate! (fn [_ _ _] nil)]
      (clojure.core.async/>!! moves {:player "Alex" :action "Search" :reply reply})
      (timer/stop-moves! moves)
      (wait-for (timer/start-turn-loop code moves 1000)) => :stopped
      (realized? reply) => true
      (game/current-player (state/get-room code)) => "Alex")))

(fact "A running game cannot be started twice"
  (let [code (started-room)]
    (state/start-game! code "Alex") => false))
