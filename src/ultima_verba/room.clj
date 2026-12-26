(ns ultima-verba.room
  (:require [ultima-verba.ai :as ai]
            [ultima-verba.case-file :as case-file]))

(defn blackwood-case []
  (let [loaded-case (case-file/load-case "blackwood.edn")]
    (if (nil? loaded-case)
      nil
      (let [all-clues (case-file/all-clues loaded-case)
            clue-texts (map (fn [clue]
                              (:text clue))
                            all-clues)
            clues-vector (vec clue-texts)]
        (assoc loaded-case :clues clues-vector)))))

(defn create-room [code case-id]
  (let [selected-case (if (= case-id 4)
                        (blackwood-case)
                        (case-file/find-case case-id))]
    (if selected-case
      {:code       code
       :case       selected-case
       :players    []
       :statements []
       :status     :waiting}
      nil)))

(defn player-exists? [room name]
  (boolean (some #(= (:name %) name) (:players room))))

(defn room-full? [room]
  (>= (count (:players room)) 5))

(defn add-player [room player]
  (if (and player
           (= (:status room) :waiting)
           (not (room-full? room))
           (not (player-exists? room (:name player))))
    (update room :players conj player)
    room))

(defn remove-player [room name]
  (if (= (:status room) :waiting)
    (update room :players
            (fn [players]
              (vec (filter #(not= (:name %) name) players))))
    room))

(defn get-player-names [room]
  (map :name (:players room)))

(defn player-count [room]
  (count (:players room)))

(defn can-start? [room]
  (and (= (:status room) :waiting)
       (>= (player-count room) 2)))

(defn start-game [room]
  (if (can-start? room)
    (assoc room :status :playing)
    room))

(defn add-statement [room name text]
  (if (and (= (:status room) :playing)
           (player-exists? room name)
           (string? text)
           (not (empty? text)))
    (update room :statements conj
            {:player name
             :text   text})
    room))

(defn get-player-statements [room name]
  (filter #(= (:player %) name) (:statements room)))

(defn finish-game [room]
  (if (= (:status room) :playing)
    (assoc room :status :finished)
    room))

(defn get-total-score [room]
  (reduce + 0 (map :score (:players room))))

(defn get-room-info [room]
  {:code            (:code room)
   :host            (:host room)
   :case            (:title (:case room))
   :players         (get-player-names room)
   :player-count    (player-count room)
   :statement-count (count (:statements room))
   :total-score     (get-total-score room)
   :status          (:status room)})

(defn create-room-with-case [code detective-case]
  (if detective-case
    {:code       code
     :case       detective-case
     :players    []
     :statements []
     :status     :waiting}
    nil))

(defn create-ai-room [code]
  (try
    (create-room-with-case code (ai/generate-case))
    (catch Exception e
      (println "AI case was not generated, using a normal case:" (.getMessage e))
      (assoc (create-room code 1) :fallback true))))

(defn visible-clues [room]
  (let [public-clues (:public-clues (:case room))
        clues (if public-clues
                public-clues
                (:clues (:case room)))
        extra (map :text (:extra-clues room))]
    (cond
      (= (:status room) :waiting) []

      (= (:status room) :finished) (vec (concat clues extra))
      :else (vec (concat (take (or (:round room) 1) clues) extra)))))

(defn get-public-case [room]
  {:title       (:title (:case room))
   :description (:description (:case room))
   :public-info (:public-info (:case room))
   :suspects    (:suspect (:case room))
   :claims      (:claims (:case room))
   :questions   (:questions (:case room))
   :clues       (visible-clues room)})

(defn get-solution [room]
  (if (= (:status room) :finished)
    (:solution (:case room))
    nil))

(defn add-extra-clue [room name action text]
  (if (= (:status room) :playing)
    (assoc room :extra-clues (conj (vec (:extra-clues room))
                                   {:player name
                                    :action action
                                    :text   text}))
    room))
