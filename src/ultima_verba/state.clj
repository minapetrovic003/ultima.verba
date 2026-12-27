(ns ultima-verba.state
  (:require [ultima-verba.room :as room]
            [ultima-verba.game :as game]
            [ultima-verba.player :as player]
            [ultima-verba.ai :as ai]
            [ultima-verba.answers :as answers]))

(def ^:dynamic *code-length* 6)

(def code-letters "ABCDEFGHJKLMNPQRSTUVWXYZ23456789")

(def rooms (ref {}))

(def player-rooms (ref {}))

(def total-statements (ref 0))

(def event-log
  (atom []
        :validator (fn [log] (every? :type log))))

(defn generate-code []
  (apply str (repeatedly *code-length* #(rand-nth code-letters))))

(defn new-code [taken-codes]
  (first (remove #(contains? taken-codes %)
                 (repeatedly generate-code))))

(defn log-event! [type data]
  (swap! event-log conj {:type type :data data}))

(defn watch-events! [key f]
  (add-watch event-log key
             (fn [_ _ old-log new-log]
               (if (> (count new-log) (count old-log))
                 (f (last new-log))))))

(defn stop-watching! [key]
  (remove-watch event-log key))

(defn get-room [code]
  (get @rooms code))

(defn room-of [name]
  (get @player-rooms name))

(defn in-some-room? [name]
  (contains? @player-rooms name))

(defn create-room! [host-name case-id]
  (let [code (dosync
               (let [host (player/create-player host-name)
                     code (new-code @rooms)
                     new-room (room/create-room code case-id)]
                 (if (and host new-room (not (in-some-room? host-name)))
                   (do
                     (alter rooms assoc code
                            (assoc (room/add-player new-room host)
                              :host host-name))
                     (alter player-rooms assoc host-name code)
                     code)
                   nil)))]
    (if code
      (log-event! :room-created {:code code :host host-name}))
    code))

(defn join-room! [code name]
  (let [joined (dosync
                 (let [current-room (get @rooms code)
                       new-player (player/create-player name)]
                   (if (and current-room
                            new-player
                            (not (in-some-room? name)))
                     (let [updated-room (room/add-player current-room new-player)]
                       (if (= updated-room current-room)
                         false
                         (do
                           (alter rooms assoc code updated-room)
                           (alter player-rooms assoc name code)
                           true)))
                     false)))]
    (if joined
      (log-event! :player-joined {:code code :name name}))
    joined))

(defn without-player [current-room name]
  (let [updated-room (room/remove-player current-room name)]
    (cond
      (zero? (room/player-count updated-room)) nil
      (= (:host updated-room) name)
      (assoc updated-room :host (first (room/get-player-names updated-room)))
      :else updated-room)))

(defn put-room [all-rooms code current-room]
  (if current-room
    (assoc all-rooms code current-room)
    (dissoc all-rooms code)))

(defn leave-room! [name]
  (let [code (dosync
               (let [code (get @player-rooms name)
                     current-room (get @rooms code)]
                 (if (and current-room (= (:status current-room) :waiting))
                   (do
                     (alter rooms put-room code (without-player current-room name))
                     (alter player-rooms dissoc name)
                     code)
                   nil)))]
    (if code
      (log-event! :player-left {:code code :name name}))
    (boolean code)))

(declare finish-answers!)

(defn leave-game! [name]
  (let [code (room-of name)
        old (dosync
              (let [r (get @rooms code)]
                (when (and (= :playing (:status r))
                           (= code (room-of name)))
                  (let [updated (game/mark-left r name)
                        active (game/active-player-names updated)]
                    (alter player-rooms dissoc name)
                    (if (empty? active)
                      (alter rooms dissoc code)
                      (alter rooms assoc code
                             (cond-> updated
                                     (= name (:host r))
                                     (assoc :host (first active))

                                     (= :investigation (:phase r))
                                     game/skip-left-players

                                     (= :investigation (:phase r))
                                     game/check-phase)))
                    r))))]

    (when old
      (when-let [box (get-in old [:answer-boxes name])]
        (deliver box {})
        (when (and (get-room code)
                   (answers/all-submitted? (:answer-boxes old)))
          (finish-answers! code)))

      (log-event! :player-left-game {:code code :name name}))

    (boolean old)))

(defn switch-room! [name new-code]
  (let [switched (dosync
                   (let [old-code (get @player-rooms name)
                         old-room (get @rooms old-code)
                         new-room (get @rooms new-code)
                         moving-player (game/find-player old-room name)]
                     (if (and old-room
                              new-room
                              (not= old-code new-code)
                              (= (:status old-room) :waiting)
                              (= (:status new-room) :waiting)
                              (not (room/room-full? new-room)))
                       (do
                         (alter rooms put-room old-code
                                (without-player old-room name))
                         (alter rooms assoc new-code
                                (room/add-player new-room moving-player))
                         (alter player-rooms assoc name new-code)
                         true)
                       false)))]
    (if switched
      (log-event! :player-switched {:name name :code new-code}))
    switched))

(defn start-game! [code name]
  (let [started (dosync
                  (let [current-room (get @rooms code)]
                    (if (and current-room (= (:status current-room) :waiting)
                           (= (:host current-room) name))
                      (let [started-room (game/setup-game current-room)]
                        (alter rooms assoc code started-room)
                        (= (:status started-room) :playing))
                      false)))]
    (if started
      (log-event! :game-started {:code code}))
    started))

(defn play-turn! [code name text]
  (dosync
    (let [current-room (get @rooms code)
          updated-room (game/play-turn current-room name text)]
      (if (and current-room (not= updated-room current-room))
        (do
          (alter rooms assoc code updated-room)
          (commute total-statements inc)
          true)
        false))))

(defn skip-turn! [code]
  (dosync
    (let [current-room (get @rooms code)
          updated-room (game/skip-turn current-room
                                       (game/current-player current-room))]
      (if (and current-room (not= updated-room current-room))
        (do
          (alter rooms assoc code updated-room)
          true)
        false))))

(defn waiting-rooms []
  (map :code (filter #(= (:status %) :waiting) (vals @rooms))))

(defn reset-state! []
  (dosync
    (ref-set rooms {})
    (ref-set player-rooms {})
    (ref-set total-statements 0))
  (reset! event-log []))

(defn create-ai-room! [host-name]
  (if (and (player/create-player host-name)
           (not (in-some-room? host-name)))
    (let [ai-room (room/create-ai-room "")
          code (dosync
                 (let [code (new-code @rooms)]
                   (if (in-some-room? host-name)
                     nil
                     (do
                       (alter rooms assoc code
                              (assoc (room/add-player ai-room (player/create-player host-name))
                                :code code
                                :host host-name))
                       (alter player-rooms assoc host-name code)
                       code))))]
      (if code
        (log-event! :room-created {:code code :host host-name}))
      code)
    nil))

(defn investigate! [code name action]
  (let [current-room (get-room code)]
    (if (and current-room
             (= (:status current-room) :playing)
             (game/players-turn? current-room name)
             (game/valid-text? action))
      (try
        (let [clue (ai/new-clue (:case current-room)
                                (room/visible-clues current-room)
                                action)
              added (dosync
                      (let [now-room (get @rooms code)]
                        (if (game/players-turn? now-room name)
                          (do
                            (alter rooms assoc code
                                   (game/skip-turn (room/add-extra-clue now-room name action clue)
                                                   name))
                            true)
                          false)))]
          (if added
            (do
              (log-event! :new-clue {:code code :name name})
              clue)
            nil))
        (catch Exception e
          (println "AI could not make a new clue:" (.getMessage e))
          nil))
      nil)))

(defn mark-contradiction! [code name first-id second-id]
  (dosync
    (let [all-rooms @rooms
          current-room (get all-rooms code)]
      (if (nil? current-room)
        false
        (let [updated-room (game/mark-contradiction
                             current-room name first-id second-id)]
          (if (= current-room updated-room)
            false
            (do
              (alter rooms assoc code updated-room)
              true)))))))


(defn next-phase! [code name]
  (dosync
    (let [all-rooms @rooms
          current-room (get all-rooms code)]
      (if (nil? current-room)
        false
        (let [host (:host current-room)
              phase (:phase current-room)]
          (if (= host name)
            (if (= phase :contradictions)
              (let [current-case (:case current-room)
                    questions (:questions current-case)]
                (if (empty? questions)
                  (let [finished-room (room/finish-game current-room)
                        new-room (assoc finished-room :phase :finished)]
                    (do
                      (alter rooms assoc code new-room)
                      true))
                  (let [player-names (game/active-player-names current-room)
                        boxes (answers/make-answer-boxes player-names)
                        room-with-phase (assoc current-room :phase :answers)
                        new-room (assoc room-with-phase :answer-boxes boxes)]
                    (do
                      (alter rooms assoc code new-room)
                      true))))
              false)
            false))))))


(defn finish-answers! [code]
  (let [selected-room (get-room code)
        boxes (:answer-boxes selected-room)
        collected-answers (answers/collect-answers boxes)
        all-answers @collected-answers
        finished
        (dosync
          (let [all-rooms @rooms
                current-room (get all-rooms code)
                phase (:phase current-room)]
            (if (= phase :answers)
              (let [room-with-points (game/score-answers
                                       current-room all-answers)
                    finished-room (room/finish-game room-with-points)
                    new-room (assoc finished-room :phase :finished)]
                (do
                  (alter rooms assoc code new-room)
                  true))
              false)))]
    (if (= finished true)
      (log-event! :game-finished {:code code})
      nil)))


(defn send-answers! [code name player-answers]
  (let [current-room (get-room code)]
    (if (nil? current-room)
      false
      (let [phase (:phase current-room)]
        (if (= phase :answers)
          (let [boxes (:answer-boxes current-room)
                room-case (:case current-room)
                submitted (answers/submit-answers!
                            room-case boxes name player-answers)]
            (if submitted
              (let [all-submitted (answers/all-submitted? boxes)]
                (do
                  (if all-submitted
                    (finish-answers! code)
                    nil)
                  true))
              false))
          false)))))


(defn get-results [code]
  (let [current-room (get-room code)
        results (game/get-results current-room)]
    results))

(defn leave-finished-room! [name]
  (dosync
    (let [code (room-of name)
          r (get @rooms code)]
      (if (= :finished (:status r))
        (do
          (alter player-rooms dissoc name)
          (when-not (some #{code} (vals @player-rooms))
            (alter rooms dissoc code))
          true)
        false))))