(ns ultima-verba.game
  (:require [ultima-verba.room :as room]))

(def roles ["The Witness"
            "The Guard"
            "The Assistant"
            "The Investigator"
            "The Archivist"])

(def max-rounds 3)

(defmacro when-status
  [room status & body]
  `(let [room# ~room]
     (if (= (:status room#) ~status)
       (do ~@body)
       room#)))


(defn clues-for-player
  "Clues are shared in turns: first clue to the first player,
  second clue to the second player and so on."
  [clues player-index player-count]
  (->> (map-indexed vector clues)
       (filter (fn [[clue-index _]]
                 (= (mod clue-index player-count) player-index)))
       (map second)
       (vec)))

(defn assign-roles [room]
  (let [players (:players room)
        clues (:clues (:case room))
        player-count (count players)]
    (assoc room :players
           (vec (map-indexed
                  (fn [index player]
                    (assoc player
                      :role (get roles index)
                      :clues (clues-for-player clues index player-count)))
                  players)))))

(defn find-player [room name]
  (first (filter #(= (:name %) name) (:players room))))

(defn get-private-card
  "Only the player with this name should see this card."
  [room name]
  (let [player (find-player room name)]
    (if player
      (select-keys player [:name :role :clues])
      nil)))

(defn get-public-players
  "Information about players that everyone can see (without clues)."
  [room]
  (map #(dissoc % :clues) (:players room)))


(defn setup-game [room]
  (let [started-room (room/start-game room)]
    (when-status started-room :playing
      (-> started-room
          (assign-roles)
          (assoc :turn 0
                 :round 1
                 :phase :investigation)))))


(defn current-player [room]
  (:name (get (:players room) (:turn room))))

(defn players-turn? [room name]
  (= (current-player room) name))

(defn next-turn [room]
  (let [next-index (inc (:turn room))]
    (if (< next-index (room/player-count room))
      (assoc room :turn next-index)
      (assoc room :turn 0 :round (inc (:round room))))))

(defn investigation-over? [room]
  (> (:round room) max-rounds))

(defn check-phase [room]
  (if (investigation-over? room)
    (assoc room :phase :contradictions)
    room))

(defn valid-text? [text]
  (and (string? text)
       (not (empty? text))))

(defn make-statement [room name text]
  {:id (inc (count (:statements room)))
   :round (:round room)
   :player name
   :text text})

(defn play-turn
  "The player on turn says something. After that the turn goes
  to the next player."
  [room name text]
  (when-status room :playing
    (if (and (= (:phase room) :investigation)
             (players-turn? room name)
             (valid-text? text))
      (-> room
          (update :statements conj (make-statement room name text))
          (next-turn)
          (check-phase))
      room)))

(defn skip-turn
  "If a player does not want to say anything, the turn just moves on."
  [room name]
  (when-status room :playing
    (if (and (= (:phase room) :investigation)
             (players-turn? room name))
      (check-phase (next-turn room))
      room)))


(defn find-statement [room id]
  (first (filter #(= (:id %) id) (:statements room))))

(defn get-round-statements [room round]
  (filter #(= (:round %) round) (:statements room)))

(defn statement-texts [statements]
  (map (fn [{:keys [id player text]}]
         (str "#" id " " player ": " text))
       statements))

(defn get-game-info [room]
  {:code (:code room)
   :case (:title (:case room))
   :phase (:phase room)
   :round (:round room)
   :on-turn (current-player room)
   :players (map :name (get-public-players room))
   :statements (statement-texts (:statements room))})
