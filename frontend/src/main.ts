if (new URLSearchParams(location.search).get("mode") === "server") {
  void import("./server");
} else {
  void import("./demo");
}
export {};
