//! Interrupt a control socket wait without injecting traffic into the network.
//! The mpsc channel remains the only source of commands and ordering.
use std::{
    io,
    net::{SocketAddr, UdpSocket},
    time::Duration,
};

#[derive(Clone, Default)]
pub(super) struct CommandWake {
    #[cfg(any(target_os = "android", target_os = "linux"))]
    signal: Option<std::sync::Arc<platform::Signal>>,
}

impl CommandWake {
    pub(super) fn new() -> Self {
        Self {
            #[cfg(any(target_os = "android", target_os = "linux"))]
            signal: platform::Signal::open().map(std::sync::Arc::new),
        }
    }

    pub(super) fn notify(&self) {
        #[cfg(any(target_os = "android", target_os = "linux"))]
        if let Some(signal) = &self.signal {
            signal.notify();
        }
    }

    /// Timeout remains configured on the socket for platforms with no wake
    /// descriptor and for failure to allocate or monitor it.
    pub(super) fn receive(
        &self,
        socket: &UdpSocket,
        bytes: &mut [u8],
        _limit: Duration,
    ) -> io::Result<(usize, SocketAddr)> {
        #[cfg(any(target_os = "android", target_os = "linux"))]
        if let Some(signal) = &self.signal {
            signal.wait(socket, _limit)?;
        }
        socket.recv_from(bytes)
    }
}

#[cfg(any(target_os = "android", target_os = "linux"))]
mod platform {
    use std::{
        fs::File,
        io::{self, Read, Write},
        net::UdpSocket,
        os::fd::{AsRawFd, FromRawFd},
        sync::atomic::{AtomicBool, Ordering},
        time::Duration,
    };

    pub(super) struct Signal {
        fd: File,
        pending: AtomicBool,
        failed: AtomicBool,
    }

    impl Signal {
        pub(super) fn open() -> Option<Self> {
            // SAFETY: eventfd takes only scalar arguments. CLOEXEC prevents
            // accidental inheritance, NONBLOCK prevents writers waiting.
            let fd = unsafe { libc::eventfd(0, libc::EFD_NONBLOCK | libc::EFD_CLOEXEC) };
            if fd < 0 {
                return None;
            }
            Some(Self {
                // SAFETY: this fresh descriptor is exclusively owned by File.
                fd: unsafe { File::from_raw_fd(fd) },
                pending: AtomicBool::new(false),
                failed: AtomicBool::new(false),
            })
        }

        pub(super) fn notify(&self) {
            if self.failed.load(Ordering::Relaxed) || self.pending.swap(true, Ordering::AcqRel) {
                return;
            }
            if (&self.fd).write_all(&1u64.to_ne_bytes()).is_err() {
                self.failed.store(true, Ordering::Release);
            }
        }

        pub(super) fn wait(&self, socket: &UdpSocket, limit: Duration) -> io::Result<()> {
            if self.failed.load(Ordering::Acquire) {
                return Ok(());
            }
            let mut fds = [
                libc::pollfd {
                    fd: socket.as_raw_fd(),
                    events: libc::POLLIN,
                    revents: 0,
                },
                libc::pollfd {
                    fd: self.fd.as_raw_fd(),
                    events: libc::POLLIN,
                    revents: 0,
                },
            ];
            let ms = limit.as_nanos().div_ceil(1_000_000).min(i32::MAX as u128) as i32;
            // SAFETY: both borrowed descriptors stay live for the call and the
            // mutable slice has exactly the length given to poll.
            let result = unsafe { libc::poll(fds.as_mut_ptr(), fds.len() as _, ms) };
            if result == 0 {
                return Err(io::ErrorKind::TimedOut.into());
            }
            if result < 0 {
                if io::Error::last_os_error().kind() == io::ErrorKind::Interrupted {
                    return Err(io::ErrorKind::Interrupted.into());
                }
                self.failed.store(true, Ordering::Release);
                return Ok(());
            }
            if fds[1].revents != 0 {
                if (&self.fd).read_exact(&mut [0u8; 8]).is_err() {
                    self.failed.store(true, Ordering::Release);
                }
                // Clear before the next command drain. Commands coalesced into
                // this wake are already queued. A later command signals again.
                self.pending.swap(false, Ordering::AcqRel);
            }
            if fds[0].revents != 0 {
                // Process one waiting datagram even when commands are queued.
                Ok(())
            } else {
                Err(io::ErrorKind::Interrupted.into())
            }
        }
    }
}
