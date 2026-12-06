(ns ultima-verba.turn-timer
  (:require [clojure.core.async
             :refer [chan >!! alts! go-loop timeout close! go <!]]
            [ultima-verba.state :as state]))

(def turn-time 30000)

(defn make-moves []
  (chan 10))

(defn send-move! [moves name text]
  (>!! moves {:player name :text text}))

(defn stop-moves! [moves]
  (close! moves))

(defn still-investigating? [current-room]
  (and (= (:status current-room) :playing)
       (= (:phase current-room) :investigation)))

(defn start-turn-loop [code moves wait-time]
  (go-loop []
    (if (still-investigating? (state/get-room code))
      (let [[move port] (alts! [moves (timeout wait-time)])]
        (cond
          (and (= port moves) (nil? move)) :stopped
          (= port moves) (do
                           (state/play-turn! code (:player move) (:text move))
                           (recur))
          :else (do
                  (state/skip-turn! code)
                  (recur))))
      :finished)))
(def room-moves (atom {}))

(defn stop-room-timer! [code]
  (if-let [moves (get @room-moves code)]
    (do
      (stop-moves! moves)
      (swap! room-moves dissoc code)
      true)
    false))

(defn start-game-with-timer! [code name wait-time]
  (if (state/start-game! code name)
    (let [moves (make-moves)
          loop-chan (start-turn-loop code moves wait-time)]
      (swap! room-moves assoc code moves)
      (go
        (<! loop-chan)
        (stop-room-timer! code))
      true)
    false))

(defn send-room-move! [code name text]
  (if-let [moves (get @room-moves code)]
    (do
      (send-move! moves name text)
      true)
    false))