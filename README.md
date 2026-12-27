# News dashboard

A static page. `data.json` is updated a few times a day, and the page, the iPad widget and the Android app all read it.

`android/` is a small Android app with a home-screen widget. A tap on the widget opens the dashboard. GitHub builds and tests it on each change to that folder. The build is not signed: the key is kept outside this repository.
