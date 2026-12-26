package nixos

import (
	"time"

	"golang.org/x/sys/unix"
)

// lutimes sets a symlink's own modification time (os.Chtimes follows the
// link, and these links point at store paths that don't exist).
func lutimes(path string, t time.Time) error {
	ts := unix.NsecToTimespec(t.UnixNano())
	return unix.UtimesNanoAt(unix.AT_FDCWD, path, []unix.Timespec{ts, ts}, unix.AT_SYMLINK_NOFOLLOW)
}
