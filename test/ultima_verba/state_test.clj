(ns ultima-verba.state-test
  (:require [midje.sweet :refer [fact => throws]]
            [ultima-verba.state :as state]
            [ultima-verba.game :as game]
            [ultima-verba.room :as room]))

(defn ready-room []
  (state/reset-state!)
  (let [code (state/create-room! "Alex" 1)]
    (state/join-room! code "Ana")
    code))

(fact "A room can be created and the creator becomes the host"
      (state/reset-state!)
      (let [code (state/create-room! "Alex" 1)]
        (count code) => 6
        (:host (state/get-room code)) => "Alex"
        (room/get-player-names (state/get-room code)) => '("Alex")
        (state/room-of "Alex") => code))

(fact "The code length can be changed with binding"
      (binding [state/*code-length* 4]
        (count (state/generate-code)) => 4)
      (count (state/generate-code)) => 6)

(fact "A new code is never one of the taken codes"
      (let [taken {"AAAAAA" {} "BBBBBB" {}}]
        (contains? taken (state/new-code taken)) => false))

(fact "A room cannot be created with a wrong case or by a player in another room"
      (state/reset-state!)
      (state/create-room! "Alex" 99) => nil
      (state/create-room! "" 1) => nil
      (state/create-room! "Alex" 1)
      (state/create-room! "Alex" 2) => nil
      (count @state/rooms) => 1)

(fact "A player can join a room with a code"
      (let [code (ready-room)]
        (room/get-player-names (state/get-room code)) => '("Alex" "Ana")
        (state/room-of "Ana") => code))

(fact "A player cannot join an unknown room or two rooms"
      (let [code (ready-room)
            other-code (state/create-room! "Mark" 1)]
        (state/join-room! "WRONG1" "Sara") => false
        (state/join-room! other-code "Ana") => false
        (room/player-count (state/get-room other-code)) => 1))

(fact "A player cannot join a full room"
      (let [code (ready-room)]
        (state/join-room! code "Mark")
        (state/join-room! code "Sara")
        (state/join-room! code "John")
        (state/join-room! code "Emma") => false
        (state/in-some-room? "Emma") => false))

(fact "A player can leave a waiting room"
      (let [code (ready-room)]
        (state/leave-room! "Ana") => true
        (room/get-player-names (state/get-room code)) => '("Alex")
        (state/in-some-room? "Ana") => false))

(fact "When the host leaves, the next player becomes the host"
      (let [code (ready-room)]
        (state/leave-room! "Alex")
        (:host (state/get-room code)) => "Ana"))

(fact "When the last player leaves, the room is removed"
      (let [code (ready-room)]
        (state/leave-room! "Alex")
        (state/leave-room! "Ana")
        (state/get-room code) => nil))

(fact "A player cannot leave after the game starts"
      (let [code (ready-room)]
        (state/start-game! code "Alex")
        (state/leave-room! "Ana") => false
        (state/room-of "Ana") => code))

(fact "A player can switch to another room"
      (let [code (ready-room)
            other-code (state/create-room! "Mark" 1)]
        (state/switch-room! "Ana" other-code) => true
        (room/get-player-names (state/get-room code)) => '("Alex")
        (room/get-player-names (state/get-room other-code)) => '("Mark" "Ana")
        (state/room-of "Ana") => other-code))

(fact "If switching fails, nothing changes in both rooms"
      (let [code (ready-room)
            other-code (state/create-room! "Mark" 1)]
        (state/join-room! other-code "Sara")
        (state/join-room! other-code "John")
        (state/join-room! other-code "Emma")
        (state/join-room! other-code "Nina")
        (state/switch-room! "Ana" other-code) => false
        (room/get-player-names (state/get-room code)) => '("Alex" "Ana")
        (room/player-count (state/get-room other-code)) => 5
        (state/room-of "Ana") => code))

(fact "Only the host can start the game"
      (let [code (ready-room)]
        (state/start-game! code "Ana") => false
        (state/start-game! code "Alex") => true
        (:status (state/get-room code)) => :playing))

(fact "Players can play turns in a started game"
      (let [code (ready-room)]
        (state/start-game! code "Alex")
        (state/play-turn! code "Ana" "Not my turn") => false
        (state/play-turn! code "Alex" "I saw the necklace.") => true
        (state/play-turn! code "Ana" "The window was open.") => true
        (count (:statements (state/get-room code))) => 2
        @state/total-statements => 2))

(fact "The current player can be skipped"
      (let [code (ready-room)]
        (state/start-game! code "Alex")
        (state/skip-turn! code) => true
        (game/current-player (state/get-room code)) => "Ana"
        (state/skip-turn! "WRONG1") => false))

(fact "Waiting rooms can be listed"
      (let [code (ready-room)
            other-code (state/create-room! "Mark" 1)]
        (state/start-game! code "Alex")
        (state/waiting-rooms) => (list other-code)))

(fact "Events are saved in the log"
      (let [code (ready-room)]
        (map :type @state/event-log) => [:room-created :player-joined]
        (:data (first @state/event-log)) => {:code code :host "Alex"}))

(fact "A watch is called when a new event is added"
      (state/reset-state!)
      (let [seen (atom [])]
        (state/watch-events! :test (fn [event] (swap! seen conj (:type event))))
        (state/create-room! "Alex" 1)
        (state/stop-watching! :test)
        (state/create-room! "Ana" 1)
        @seen => [:room-created]))

(fact "The event log does not accept events without a type"
      (state/reset-state!)
      (swap! state/event-log conj {:data "no type"}) => (throws IllegalStateException)
      @state/event-log => [])
