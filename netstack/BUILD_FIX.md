# gVisor Android build

The build script registers the pinned `golang.org/x/mobile/cmd/gomobile` and `golang.org/x/mobile/cmd/gobind` commands with `go get -tool` before installing them. This is required by recent gomobile versions, which reject builds when `golang.org/x/mobile` is not registered in the current module tool dependency graph.
