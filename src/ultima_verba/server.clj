(ns ultima-verba.server
  (:require [ring.adapter.jetty :as jetty]))

(defn handler [request]
  {:status 200
   :headers {"Content-Type" "text/plain"}
   :body "Game server is running!!!"})

(defn start-server [port]
  (jetty/run-jetty handler {:port port :join? false}))

(defn -main []
  (start-server 3000)
  (println "Server started -> http://localhost:3000"))