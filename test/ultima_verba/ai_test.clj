(ns ultima-verba.ai-test
  (:require [midje.sweet :refer [fact => throws]]
            [ultima-verba.local-llm :as llm]
            [cheshire.core :as json]
            [ultima-verba.ai :as ai]
            [ultima-verba.room :as room]
            [ultima-verba.state :as state]
            [ultima-verba.case-file :as case-file]
            [ultima-verba.game :as game]))

(def fake-case
  {:id "test-id"
   :title "The Stolen Painting"
   :description "A painting disappeared from the museum."
   :clues ["Clue one" "Clue two" "Clue three" "Clue four" "Clue five"]
   :suspect ["Hans Muller" "Yuki Tanaka" "Pierre Dubois"]
   :solution "Yuki Tanaka took the painting at night."})

(def fake-ai-data
  {:title "The Stolen Painting"
   :description "A painting disappeared from a museum."
   :suspects ["Alex" "Ana" "Mark"]
   :locations ["Gallery" "Office" "Garden"]
   :publicInfo ["The museum opened at nine."
                "Three people were inside."
                "The painting was valuable."]
   :publicClues ["A window was open."
                 "A camera was broken."
                 "A glove was found."]
   :privateClues ["You saw Alex near the gallery."
                  "The back door was locked."
                  "A key was missing."
                  "The camera stopped at ten."
                  "There was paint on a glove."]
   :events ["enter the gallery"
            "open the office door"]
   :explanation "Alex entered the gallery and stole the painting."})

(defn started-ai-room []
  (-> (room/create-room-with-case "ABC123" fake-case)
      (room/add-player {:name "Alex" :score 0})
      (room/add-player {:name "Ana" :score 0})
      (game/setup-game)))

(fact "Room can be made with AI case"
      (with-redefs [ai/generate-case (fn [] fake-case)]
        (let [ai-room (room/create-ai-room "ABC123")]
          (:title (:case ai-room)) => "The Stolen Painting"
          (:status ai-room) => :waiting)))

(fact "If the AI does not work, a normal case is used"
      (with-redefs [ai/generate-case (fn [] (throw (Exception. "Missing model")))]
        (:title (:case (room/create-ai-room "ABC123"))) => "The Missing Necklace"))

(fact "All players in one room have the same AI case"
      (state/reset-state!)
      (with-redefs [ai/generate-case (fn [] fake-case)]
        (let [code (state/create-ai-room! "Alex")]
          (state/join-room! code "Ana")
          (state/join-room! code "Mark")
          (:id (:case (state/get-room code))) => "test-id"
          (:host (state/get-room code)) => "Alex"
          (state/start-game! code "Alex") => true
          (count (:clues (game/get-private-card (state/get-room code) "Alex"))) => 2
          (count (:clues (game/get-private-card (state/get-room code) "Mark"))) => 1)))

(fact "The AI is not called for a player who is already in a room"
      (state/reset-state!)
      (let [called (atom 0)]
        (with-redefs [ai/generate-case (fn [] (swap! called inc) fake-case)]
          (state/create-room! "Alex" 1)
          (state/create-ai-room! "Alex") => nil
          (state/create-ai-room! "") => nil
          @called => 0)))

(fact "The solution is hidden until the game is finished"
      (let [ai-room (started-ai-room)]
        (contains? (room/get-public-case ai-room) :solution) => false
        (room/get-solution ai-room) => nil
        (room/get-solution (room/finish-game ai-room))
        => "Yuki Tanaka took the painting at night."))

(fact "Clues are shown one by one, a new one every round"
      (let [waiting-room (room/create-room-with-case "ABC123" fake-case)
            started (started-ai-room)
            round-two (-> started
                          (game/play-turn "Alex" "Hello")
                          (game/play-turn "Ana" "Hi"))]
        (room/visible-clues waiting-room) => []
        (room/visible-clues started) => ["Clue one"]
        (room/visible-clues round-two) => ["Clue one" "Clue two"]
        (count (room/visible-clues (room/finish-game round-two))) => 5))

(fact "Extra clues are shown to everyone"
      (let [ai-room (room/add-extra-clue (started-ai-room)
                                         "Alex" "search the garden" "A ladder was found.")]
        (room/visible-clues ai-room) => ["Clue one" "A ladder was found."]
        (:player (first (:extra-clues ai-room))) => "Alex"))

(fact "The AI makes a new clue from the answer"
      (with-redefs [llm/complete (fn [_ _ _]
                                "{\"clue\": \"A ladder was found.\"}")]
        (ai/new-clue fake-case ["Clue one"] "search the garden") => "A ladder was found."))

(fact "A wrong AI answer is not accepted"
      (with-redefs [llm/complete (fn [_ _ _] "this is not json")]
        (ai/new-clue fake-case ["Clue one"] "search") => (throws Exception))
      (with-redefs [llm/complete (fn [_ _ _] "{\"text\": \"no clue key\"}")]
        (ai/new-clue fake-case ["Clue one"] "search") => (throws Exception)))

(fact "The player on turn can investigate and the turn goes on"
      (state/reset-state!)
      (with-redefs [ai/new-clue (fn [detective-case known-clues action] "A ladder was found.")]
        (let [code (state/create-room! "Alex" 1)]
          (state/join-room! code "Ana")
          (state/start-game! code "Alex")
          (state/investigate! code "Ana" "search the garden") => nil
          (state/investigate! code "Alex" "search the garden") => "A ladder was found."
          (:text (first (:extra-clues (state/get-room code)))) => "A ladder was found."
          (game/current-player (state/get-room code)) => "Ana")))

(fact "If the AI does not answer, nothing changes"
      (state/reset-state!)
      (with-redefs [ai/new-clue (fn [detective-case known-clues action]
                                  (throw (Exception. "Connection refused")))]
        (let [code (state/create-room! "Alex" 1)]
          (state/join-room! code "Ana")
          (state/start-game! code "Alex")
          (state/investigate! code "Alex" "search the garden") => nil
          (:extra-clues (state/get-room code)) => nil
          (game/current-player (state/get-room code)) => "Alex")))

(fact "The AI never changes the solution of the case"
      (state/reset-state!)
      (with-redefs [ai/generate-case (fn [] fake-case)
                    ai/new-clue (fn [detective-case known-clues action] "Hans was at home.")]
        (let [code (state/create-ai-room! "Alex")]
          (state/join-room! code "Ana")
          (state/start-game! code "Alex")
          (state/investigate! code "Alex" "talk to Hans")
          (:solution (:case (state/get-room code)))
          => "Yuki Tanaka took the painting at night.")))


(fact "AI creates five investigation roles"
      (let [roles (ai/make-roles (:privateClues fake-ai-data))]
        (count roles) => 5
        (:name (first roles)) => "The Witness"
        (get-in roles [0 :clues 0 :id]) => :c1))

(fact "Each suspect makes two statements"
      (let [claims (ai/make-claims fake-ai-data)]
        (frequencies (map :person claims)) => {"Alex" 2 "Ana" 2 "Mark" 2}))

(fact "Shuffling keeps the right pairs and leaves two neutral statements"
      (let [mystery (ai/make-case fake-ai-data)
            claims (:claims mystery)
            text-for (fn [id] (:text (case-file/find-claim mystery id)))
            pairs (mapv #(mapv text-for %) (:contradictions mystery))]
        (count (distinct (map :id claims))) => 6
        pairs => [["I did not enter the gallery." "I saw Alex enter the gallery."]
                  ["I did not open the office door." "I saw Ana open the office door."]]))

(fact "Public and private clues cannot repeat"
      (let [data (assoc-in fake-ai-data [:privateClues 0] " A WINDOW WAS OPEN. ")]
        (with-redefs [llm/complete (fn [_ _ _] (json/generate-string data))]
          (ai/generate-case) => (throws Exception))))

(fact "Investigation cannot return a known clue"
      (with-redefs [llm/complete (fn [_ _ _] (json/generate-string {:clue " Dust "}))]
        (ai/new-clue fake-case ["dust"] "inspect frame") => (throws Exception)))

(fact "AI creates questions with correct points"
      (let [questions (ai/make-questions
                        (:suspects fake-ai-data)
                        (:locations fake-ai-data))]
        (count questions) => 2
        (:points (first questions)) => 30
        (:points (second questions)) => 20))

(fact "AI case contains the correct solution"
      (let [detective-case (ai/make-case fake-ai-data)]
        (get-in detective-case [:solution :culprit]) => "Alex"
        (get-in detective-case [:solution :location]) => "Gallery"))

(fact "AI generates a valid detective case"
      (with-redefs [llm/complete
                    (fn [_ _ _]
                      (json/generate-string fake-ai-data))]
        (let [detective-case (ai/generate-case)]
          (case-file/valid-ai-case? detective-case) => true
          (count (:roles detective-case)) => 5
          (count (:contradictions detective-case)) => 2
          (case-file/max-points detective-case) => 50)))

(fact "AI rejects a case with only one private clue"
      (let [invalid-data (assoc fake-ai-data
                           :privateClues ["One clue"])]
        (with-redefs [llm/complete
                      (fn [_ _ _]
                        (json/generate-string invalid-data))]
          (ai/generate-case) => (throws Exception))))

(fact "AI rejects duplicate suspects"
      (let [invalid-data (assoc fake-ai-data
                           :suspects ["Alex" "Alex" "Mark"])]
        (with-redefs [llm/complete
                      (fn [_ _ _]
                        (json/generate-string invalid-data))]
          (ai/generate-case) => (throws Exception))))

(fact "Players receive private clues from an AI case"
      (let [detective-case (ai/make-case fake-ai-data)
            ai-room (-> (room/create-room-with-case
                          "ABC123" detective-case)
                        (room/add-player {:name "Alex" :score 0})
                        (room/add-player {:name "Ana" :score 0})
                        (game/setup-game))]

        (count (:clues (game/get-private-card ai-room "Alex")))
        => 3

        (count (:clues (game/get-private-card ai-room "Ana")))
        => 2))

(fact "AI does not receive the solution"
      (with-redefs [llm/complete (fn [prompt _ _]
                                   (when (.contains prompt (:solution fake-case))
                                     (throw (Exception. "Solution is visible")))
                                   (json/generate-string {:clue "Dust on the frame."}))]
        (ai/new-clue fake-case [] "inspect frame") => "Dust on the frame."))

(fact "AI tries once more after repeated clues"
      (let [bad (assoc-in fake-ai-data [:privateClues 0] "A window was open.")
            responses (atom [bad fake-ai-data])]
        (with-redefs [llm/complete (fn [_ _ _]
                                     (let [data (first @responses)]
                                       (swap! responses rest)
                                       (json/generate-string data)))]
          (:title (ai/generate-case)) => "The Stolen Painting")))