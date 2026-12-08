(ns ultima-verba.game-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.game :as game]
            [ultima-verba.room :as room]
            [ultima-verba.player :as player]))

(defn make-room [names]
  (reduce room/add-player
          (room/create-room "ABC123" 1)
          (map player/create-player names)))

(fact "Clues are shared between players"
      (game/clues-for-player ["a" "b" "c"] 0 2) => ["a" "c"]
      (game/clues-for-player ["a" "b" "c"] 1 2) => ["b"]
      (game/clues-for-player ["a" "b" "c"] 2 3) => ["c"])

(fact "Every player gets a role and different clues"
      (let [ready-room (game/assign-roles (make-room ["Alex" "Ana" "Mark"]))]
        (:role (game/find-player ready-room "Alex")) => "The Witness"
        (:role (game/find-player ready-room "Ana")) => "The Guard"
        (:role (game/find-player ready-room "Mark")) => "The Assistant"
        (:clues (game/find-player ready-room "Alex")) => ["The window was open"]
        (:clues (game/find-player ready-room "Ana")) => ["One guest left early"]))

(fact "A player can see only their own private card"
      (let [ready-room (game/assign-roles (make-room ["Alex" "Ana"]))]
        (game/get-private-card ready-room "Ana")
        => {:name "Ana" :role "The Guard" :clues ["One guest left early"]}
        (game/get-private-card ready-room "Unknown") => nil))

(fact "Public player info does not show clues"
      (let [ready-room (game/assign-roles (make-room ["Alex" "Ana"]))]
        (some :clues (game/get-public-players ready-room)) => nil))

(fact "A game can be set up with at least two players"
      (let [game-room (game/setup-game (make-room ["Alex" "Ana"]))]
        (:status game-room) => :playing
        (:phase game-room) => :investigation
        (:round game-room) => 1
        (game/current-player game-room) => "Alex"))

(fact "A game cannot be set up with only one player"
      (let [one-player-room (make-room ["Alex"])]
        (game/setup-game one-player-room) => one-player-room))

(fact "Only the player on turn can play"
      (let [game-room (game/setup-game (make-room ["Alex" "Ana"]))]
        (game/play-turn game-room "Ana" "Hello") => game-room
        (game/current-player (game/play-turn game-room "Alex" "Hello")) => "Ana"))

(fact "Empty statements are not accepted"
      (let [game-room (game/setup-game (make-room ["Alex" "Ana"]))]
        (game/play-turn game-room "Alex" "") => game-room))

(fact "Statements get an id and a round number"
      (let [game-room (-> (make-room ["Alex" "Ana"])
                          (game/setup-game)
                          (game/play-turn "Alex" "I saw the necklace at 22:15.")
                          (game/play-turn "Ana" "A guest left at 22:30.")
                          (game/play-turn "Alex" "The window was open."))]
        (game/find-statement game-room 1)
        => {:id 1 :round 1 :player "Alex" :text "I saw the necklace at 22:15."}
        (:round (game/find-statement game-room 3)) => 2
        (count (game/get-round-statements game-room 1)) => 2
        (game/find-statement game-room 10) => nil))

(fact "A new round starts after every player plays"
      (let [game-room (-> (make-room ["Alex" "Ana"])
                          (game/setup-game)
                          (game/play-turn "Alex" "First")
                          (game/play-turn "Ana" "Second"))]
        (:round game-room) => 2
        (game/current-player game-room) => "Alex"))

(fact "A player can skip a turn"
      (let [game-room (-> (make-room ["Alex" "Ana"])
                          (game/setup-game)
                          (game/skip-turn "Alex"))]
        (game/current-player game-room) => "Ana"
        (count (:statements game-room)) => 0))

(fact "Investigation ends after the last round"
      (let [game-room (reduce (fn [r _]
                                (game/skip-turn r (game/current-player r)))
                              (game/setup-game (make-room ["Alex" "Ana"]))
                              (range 6))]
        (game/investigation-over? game-room) => true
        (:phase game-room) => :contradictions
        (game/play-turn game-room "Alex" "Too late") => game-room))

(fact "Turns cannot be played before the game starts"
      (let [waiting-room (make-room ["Alex" "Ana"])]
        (game/play-turn waiting-room "Alex" "Hello") => waiting-room))

(fact "Game info shows statements as text"
      (let [game-room (-> (make-room ["Alex" "Ana"])
                          (game/setup-game)
                          (game/play-turn "Alex" "I saw someone."))]
        (:statements (game/get-game-info game-room)) => ["#1 Alex: I saw someone."]
        (:on-turn (game/get-game-info game-room)) => "Ana"))

(fact "The when-status macro returns the room when status is wrong"
      (let [waiting-room (make-room ["Alex" "Ana"])]
        (game/when-status waiting-room :playing :changed) => waiting-room
        (game/when-status waiting-room :waiting :changed) => :changed))
