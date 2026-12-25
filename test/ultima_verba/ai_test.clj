(ns ultima-verba.ai-test
  (:require [midje.sweet :refer [fact => throws]]
            [ultima-verba.local-llm :as llm]
            [cheshire.core :as json]
            [ultima-verba.ai :as ai]
            [ultima-verba.room :as room]
            [ultima-verba.state :as state]
            [ultima-verba.game :as game]))

(def fake-case
  {:id "test-id"
   :title "The Stolen Painting"
   :description "A painting disappeared from the museum."
   :clues ["Clue one" "Clue two" "Clue three" "Clue four" "Clue five"]
   :suspect ["Hans Muller" "Yuki Tanaka" "Pierre Dubois"]
   :solution "Yuki Tanaka took the painting at night."})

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

(fact "AI generates a valid case"
      (let [valid-case (dissoc fake-case :id)]
        (with-redefs [llm/complete (fn [_ _ _]
                                     (json/generate-string valid-case))]
          (dissoc (ai/generate-case) :id) => valid-case)))

(fact "AI rejects a case with only one clue"
      (let [invalid-case (assoc fake-case :clues ["one"])]
        (with-redefs [llm/complete (fn [_ _ _]
                                     (json/generate-string invalid-case))]
          (ai/generate-case) => (throws Exception))))

(fact "AI does not receive the solution"
      (with-redefs [llm/complete (fn [prompt _ _]
                                   (when (.contains prompt (:solution fake-case))
                                     (throw (Exception. "Solution is visible")))
                                   (json/generate-string {:clue "Dust on the frame."}))]
        (ai/new-clue fake-case [] "inspect frame") => "Dust on the frame."))
