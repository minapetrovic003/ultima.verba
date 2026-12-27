(ns ultima-verba.turn-timer
  (:require [ultima-verba.game :as game]
            [clojure.core.async
             :refer [chan >!! alts! go-loop timeout close! go <! thread offer!]]
            [ultima-verba.state :as state]))

(def turn-time 30000)
(def room-moves (atom {}))
(def clocks (atom {}))

(defn make-moves []
  (chan 10))

(defn send-move! [moves name text]
  (>!! moves {:player name :text text}))

(defn stop-moves! [moves]
  (close! moves))

(defn still-investigating? [room]
  (and (= (:status room) :playing)
       (= (:phase room) :investigation)))

(defn now []
  (System/currentTimeMillis))

(defn time-left [code]
  (when-let [end (get @clocks code)]
    (if (= end :paused)
      :paused
      (max 0 (- end (now))))))

(defn start-turn-loop [code moves wait-time]
  (go-loop [end (+ (now) wait-time)]
    (if (still-investigating? (state/get-room code))
      (do
        (swap! clocks assoc code end)
        (let [[move port] (alts! [(timeout (time-left code)) moves] :priority true)
              {:keys [player text action reply]} move]
          (cond
            (not= port moves)
            (do
              (state/skip-turn! code)
              (recur (+ (now) wait-time)))

            (nil? move)
            (do
              (swap! clocks dissoc code)
              :stopped)

            (:leave move)
            (let [on-turn (= player (game/current-player (state/get-room code)))
                  left (state/leave-game! player)]
              (deliver reply left)
              (recur (if (and left on-turn)
                       (+ (now) wait-time)
                       end)))
            action
            (let [remaining (time-left code)
                  _ (swap! clocks assoc code :paused)
                  clue (<! (thread (state/investigate! code player action)))]
              (deliver reply clue)
              (recur (+ (now) (if clue wait-time remaining))))

            :else
            (let [played (state/play-turn! code player text)]
              (when reply (deliver reply played))
              (recur (if played (+ (now) wait-time) end))))))
      (do
        (swap! clocks dissoc code)
        :finished))))

(defn stop-room-timer! [code]
  (when-let [moves (get @room-moves code)]
    (stop-moves! moves)
    (swap! room-moves dissoc code)
    true))

(defn start-game-with-timer! [code name wait-time]
  (if (state/start-game! code name)
    (let [moves (chan)
          loop-chan (start-turn-loop code moves wait-time)]
      (swap! room-moves assoc code moves)
      (go
        (<! loop-chan)
        (stop-room-timer! code))
      true)
    false))

(defn submit-move! [code move]
  (when-let [moves (get @room-moves code)]
    (let [reply (promise)]
      (when (offer! moves (assoc move :reply reply))
        @reply))))

(defn send-room-move! [code name text]
  (submit-move! code {:player name :text text}))

(defn investigate! [code name action]
  (when (and (string? action) (not-empty action))
    (submit-move! code {:player name :action action})))
