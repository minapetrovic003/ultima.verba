(ns ultima-verba.game
  (:require [ultima-verba.room :as room]
            [ultima-verba.player :as player]
            [ultima-verba.case-file :as case-file]
            [clojure.string :as string]))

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

(defn assign-simple-roles [room]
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

(defn assign-case-roles [room]
  (let [players (:players room)
        player-count (count players)
        parts (case-file/split-roles (:case room) player-count)]
    (assoc room :players
                (vec (map-indexed
                       (fn [index player]
                         (let [part (get parts index)
                               role-names (:roles part)
                               clue-maps (:clues part)
                               clue-texts (vec (map :text clue-maps))]
                           (assoc player
                             :role (string/join ", " role-names)
                             :clues clue-texts)))
                       players)))))

(defn assign-roles [room]
  (if (:roles (:case room))
    (assign-case-roles room)
    (assign-simple-roles room)))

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

(defn mark-left [room name]
  (assoc room :players
              (mapv (fn [player]
                      (if (= (:name player) name)
                        (assoc player :left true)
                        player))
                    (:players room))))

(defn active-player-names [room]
  (map :name
       (filter (fn [player]
                 (not (:left player)))
               (:players room))))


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
  {:id     (inc (count (:statements room)))
   :round  (:round room)
   :player name
   :text   text})

(defn skip-left-players [room]
  (loop [room room
         tries 0]
    (if (and (:left (find-player room (current-player room)))
             (< tries (room/player-count room))
             (not (investigation-over? room)))
      (recur (next-turn room) (inc tries))
      room)))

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
                     (skip-left-players)
                     (check-phase))
                 room)))

(defn skip-turn
  "If a player does not want to say anything, the turn just moves on."
  [room name]
  (when-status room :playing
               (if (and (= (:phase room) :investigation)
                        (players-turn? room name))
                 (check-phase (skip-left-players (next-turn room)))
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
  {:code       (:code room)
   :case       (:title (:case room))
   :phase      (:phase room)
   :round      (:round room)
   :on-turn    (current-player room)
   :players    (map :name (get-public-players room))
   :statements (statement-texts (:statements room))})

(defn real-contradiction? [room first-id second-id]
  (let [current-case (:case room)
        contradictions (:contradictions current-case)
        first-pair [first-id second-id]
        second-pair [second-id first-id]
        found (filter (fn [pair]
                        (if (= pair first-pair)
                          true
                          (if (= pair second-pair)
                            true
                            false)))
                      contradictions)]
    (if (> (count found) 0)
      true
      false)))

(defn already-marked? [room name first-id second-id]
  (let [marked (:marked room)
        first-pair [first-id second-id]
        second-pair [second-id first-id]
        found (filter (fn [mark]
                        (if (= (:player mark) name)
                          (if (= (:pair mark) first-pair)
                            true
                            (if (= (:pair mark) second-pair)
                              true
                              false))
                          false))
                      marked)]
    (if (> (count found) 0)
      true
      false)))

(defn change-score [room name points]
  (let [players (:players room)
        changed-players
        (map (fn [current-player]
               (let [player-name (:name current-player)]
                 (if (= player-name name)
                   (player/add-points current-player points)
                   current-player)))
             players)
        new-players (vec changed-players)
        new-room (assoc room :players new-players)]
    new-room))

(defn mark-contradiction [room name first-id second-id]
  (if (= (:phase room) :contradictions)
    (if (room/player-exists? room name)
      (if (not= first-id second-id)
        (if (not (already-marked? room name first-id second-id))
          (let [correct (real-contradiction? room first-id second-id)
                points (if correct
                         10
                         -5)
                new-mark {:player  name
                          :pair    [first-id second-id]
                          :correct correct}
                old-marked (:marked room)
                marked-vector (vec old-marked)
                new-marked (conj marked-vector new-mark)
                updated-room (assoc room :marked new-marked)
                final-room (change-score updated-room name points)]
            final-room)
          room)
        room)
      room)
    room))


(defn answer-points [detective-case answers]
  (let [questions (:questions detective-case)
        solution (:solution detective-case)]
    (loop [remaining-questions questions
           total-points 0]
      (if (empty? remaining-questions)
        total-points
        (let [question (first remaining-questions)
              question-id (:id question)
              player-answer (get answers question-id)
              correct-answer (get solution question-id)
              question-points (:points question)
              earned-points (if (= player-answer correct-answer)
                              question-points
                              0)
              new-total (+ total-points earned-points)]
          (recur (rest remaining-questions)
                 new-total))))))

(defn score-answers [room all-answers]
  (loop [current-room room
         remaining-answers (seq all-answers)]
    (if (empty? remaining-answers)
      current-room
      (let [current-answer (first remaining-answers)
            name (first current-answer)
            answers (second current-answer)
            current-case (:case current-room)
            points (answer-points current-case answers)
            updated-room (change-score current-room name points)]
        (recur updated-room
               (rest remaining-answers))))))

(defn ranking [room]
  (let [players (remove :left (:players room))
        sorted-players (sort-by :score players)
        reversed-players (reverse sorted-players)]
    (map (fn [current-player]
           (let [current-name (:name current-player)
                 current-score (:score current-player)
                 better-players
                 (filter (fn [other-player]
                           (if (> (:score other-player) current-score)
                             true
                             false))
                         reversed-players)
                 number-of-better-players (count better-players)
                 place (+ number-of-better-players 1)]
             {:name  current-name
              :score current-score
              :place place}))
         reversed-players)))

(defn get-results [room]
  (let [status (:status room)]
    (if (= status :finished)
      (let [current-case (:case room)
            title (:title current-case)
            solution (:solution current-case)
            explanation (:explanation current-case)
            marked (:marked room)
            correct-marks (filter (fn [mark]
                                    (if (:correct mark)
                                      true
                                      false))
                                  marked)
            player-ranking (ranking room)
            results {:title                title
                     :solution             solution
                     :explanation          explanation
                     :found-contradictions correct-marks
                     :ranking              player-ranking}]
        results)
      nil)))
