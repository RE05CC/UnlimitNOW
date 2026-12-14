//! Host checks for an isolated input wake-up experiment. No app linkage.
#[cfg(test)]
mod wake;

#[cfg(all(test, any(target_os = "linux", target_os = "android")))]
mod checks {
    use super::wake::CommandWake;
    use std::io::ErrorKind;
    use std::net::UdpSocket;
    use std::time::Duration;

    fn loopback() -> UdpSocket {
        let socket = UdpSocket::bind("127.0.0.1:0").unwrap();
        socket
            .set_read_timeout(Some(Duration::from_secs(1)))
            .unwrap();
        socket
    }

    #[test]
    fn notifications_coalesce_and_rearm() {
        let socket = loopback();
        let wake = CommandWake::new();
        for _ in 0..4 {
            for _ in 0..128 {
                wake.notify();
            }
            assert_eq!(
                wake.receive(&socket, &mut [0; 8], Duration::ZERO)
                    .unwrap_err()
                    .kind(),
                ErrorKind::Interrupted
            );
            assert_eq!(
                wake.receive(&socket, &mut [0; 8], Duration::ZERO)
                    .unwrap_err()
                    .kind(),
                ErrorKind::TimedOut
            );
        }
    }

    #[test]
    fn ready_datagram_survives_simultaneous_wake_and_socket_fallback() {
        let socket = loopback();
        let source = loopback();
        for wake in [CommandWake::new(), CommandWake::default()] {
            source
                .send_to(b"fixture", socket.local_addr().unwrap())
                .unwrap();
            wake.notify();
            let mut bytes = [0; 16];
            let (n, addr) = wake
                .receive(&socket, &mut bytes, Duration::from_secs(1))
                .unwrap();
            assert_eq!(&bytes[..n], b"fixture");
            assert_eq!(addr, source.local_addr().unwrap());
        }
    }
}

#[cfg(all(test, any(target_os = "linux", target_os = "android")))]
mod benchmark;
