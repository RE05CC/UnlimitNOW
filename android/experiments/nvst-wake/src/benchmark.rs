//! Matched loopback schedules to compare socket timeouts and eventfd + poll.
//! This is a wait-path measurement. It does not simulate a decoder or a network.
use super::wake::CommandWake;
use std::io::ErrorKind;
use std::net::UdpSocket;
use std::sync::mpsc::{self, TryRecvError, TrySendError};
use std::thread;
use std::time::{Duration, Instant};

const POLL: Duration = Duration::from_millis(1);
const TICK: Duration = Duration::from_millis(10);
const SLOTS: usize = 128;
const BUDGET: usize = 32;

#[derive(Clone, Copy)]
struct Case {
    name: &'static str,
    input_us: u64,
    burst: usize,
    udp_us: u64,
}

#[derive(Default)]
struct Report {
    commands: Vec<usize>,
    ages: Vec<u64>,
    drift: Vec<u64>,
    udp: Vec<usize>,
    udp_age: Vec<u64>,
    timeouts: usize,
    wakes: usize,
    cpu_us: u64,
    stop_us: u64,
}

fn thread_cpu_us() -> u64 {
    let mut time = std::mem::MaybeUninit::<libc::timespec>::uninit();
    // SAFETY: clock_gettime initializes the timespec on success.
    let status = unsafe { libc::clock_gettime(libc::CLOCK_THREAD_CPUTIME_ID, time.as_mut_ptr()) };
    assert_eq!(status, 0);
    let time = unsafe { time.assume_init() };
    time.tv_sec as u64 * 1_000_000 + time.tv_nsec as u64 / 1000
}

fn percentile(values: &mut [u64], p: usize) -> u64 {
    if values.is_empty() {
        return 0;
    }
    values.sort_unstable();
    values[(values.len() * p).div_ceil(100) - 1]
}

fn trial(case: Case, signal: bool, duration: Duration, run: usize) {
    let socket = UdpSocket::bind("127.0.0.1:0").unwrap();
    let destination = socket.local_addr().unwrap();
    let source = UdpSocket::bind("127.0.0.1:0").unwrap();
    let from = source.local_addr().unwrap();
    socket.set_read_timeout(Some(POLL)).unwrap();
    let wake = if signal {
        CommandWake::new()
    } else {
        CommandWake::default()
    };
    let receiver_wake = wake.clone();
    let (tx, rx) = mpsc::sync_channel::<(usize, Instant)>(SLOTS);
    let (ready, start) = mpsc::sync_channel(0);
    let origin = Instant::now();
    let worker = thread::spawn(move || {
        let mut r = Report::default();
        let mut bytes = [0; 1200];
        let mut timeout = POLL;
        let cpu = thread_cpu_us();
        ready.send(()).unwrap();
        let mut deadline = Instant::now() + TICK;
        'worker: loop {
            for _ in 0..BUDGET {
                match rx.try_recv() {
                    Ok((id, queued)) => {
                        r.commands.push(id);
                        r.ages.push(queued.elapsed().as_micros() as u64);
                    }
                    Err(TryRecvError::Empty) => break,
                    Err(TryRecvError::Disconnected) => break 'worker,
                }
            }
            let now = Instant::now();
            assert!(
                origin.elapsed() < duration + Duration::from_secs(3),
                "worker stalled"
            );
            while now >= deadline {
                r.drift.push((now - deadline).as_micros() as u64);
                deadline += TICK;
            }
            let limit = (deadline - now).min(POLL);
            if limit != timeout {
                socket.set_read_timeout(Some(limit)).unwrap();
                timeout = limit;
            }
            match receiver_wake.receive(&socket, &mut bytes, limit) {
                Ok((n, addr)) => {
                    assert_eq!((n, addr), (bytes.len(), from));
                    r.udp
                        .push(u64::from_ne_bytes(bytes[..8].try_into().unwrap()) as usize);
                    let sent = u64::from_ne_bytes(bytes[8..16].try_into().unwrap());
                    r.udp_age.push(origin.elapsed().as_micros() as u64 - sent);
                }
                Err(e) if e.kind() == ErrorKind::Interrupted => r.wakes += 1,
                Err(e) if matches!(e.kind(), ErrorKind::TimedOut | ErrorKind::WouldBlock) => {
                    r.timeouts += 1
                }
                Err(e) => panic!("receive failed: {e}"),
            }
        }
        r.cpu_us = thread_cpu_us() - cpu;
        (r, Instant::now())
    });
    start.recv().unwrap();
    let mut expected = Vec::new();
    let mut attempts = 0;
    let mut datagrams = 0u64;
    let cpu = thread_cpu_us();
    let begin = Instant::now();
    let mut input = begin + Duration::from_micros(433);
    let mut udp = if case.udp_us == 0 {
        begin + duration
    } else {
        input
    };
    // Replay absolute times. Do not shift the whole schedule if a wake is late.
    while input.min(udp) < begin + duration {
        let next = input.min(udp);
        thread::sleep(next.saturating_duration_since(Instant::now()));
        if udp == next {
            let mut data = [0; 1200];
            data[..8].copy_from_slice(&datagrams.to_ne_bytes());
            data[8..16].copy_from_slice(&(origin.elapsed().as_micros() as u64).to_ne_bytes());
            source.send_to(&data, destination).unwrap();
            datagrams += 1;
            udp += Duration::from_micros(case.udp_us);
        }
        if input == next {
            for _ in 0..case.burst {
                attempts += 1;
                match tx.try_send((attempts, Instant::now())) {
                    Ok(()) => {
                        expected.push(attempts);
                        wake.notify();
                    }
                    Err(TrySendError::Full(_)) => (),
                    Err(e) => panic!("unexpected disconnect: {e}"),
                }
            }
            input += Duration::from_micros(case.input_us);
        }
    }
    // Give the UDP tail a fixed drain window. Do not hide delayed or missing packets.
    thread::sleep((begin + duration + TICK).saturating_duration_since(Instant::now()));
    let stop = Instant::now();
    drop(tx);
    wake.notify();
    let sender_cpu = thread_cpu_us() - cpu;
    let (mut r, stopped) = worker.join().unwrap();
    r.stop_us = (stopped - stop).as_micros() as u64;
    assert_eq!(
        r.commands, expected,
        "accepted commands lost, duplicated or reordered"
    );
    assert!(r.udp.windows(2).all(|seq| seq[0] < seq[1]));
    println!(
        "wait,{},{run},{signal},{attempts},{},{},{},{},{},{},{},{},{},{},{},{},{},{},{}",
        case.name,
        attempts - expected.len(),
        percentile(&mut r.ages, 50),
        percentile(&mut r.ages, 95),
        percentile(&mut r.ages, 99),
        r.cpu_us,
        sender_cpu,
        r.timeouts,
        r.wakes,
        datagrams,
        datagrams as usize - r.udp.len(),
        percentile(&mut r.udp_age, 99),
        r.drift.len(),
        percentile(&mut r.drift, 99),
        r.stop_us,
        (stopped - begin).as_micros()
    );
    assert_eq!(
        r.udp.len(),
        datagrams as usize,
        "lost UDP or failed to drain"
    );
}

#[test]
#[ignore = "loopback timing experiment: use --release --ignored --nocapture --test-threads=1"]
fn alternating_control_schedules() {
    println!(
        "type,case,run,eventfd,attempts,rejected,age_p50_us,age_p95_us,age_p99_us,worker_cpu_us,sender_cpu_us,timeouts,interrupts,udp_sent,udp_missing,udp_p99_us,ticks,drift_p99_us,stop_us,total_us"
    );
    for (name, input_us, burst, udp_us) in [
        ("quiet", 16_667, 1, 0),
        ("audio", 8_333, 1, 20_000),
        ("busy", 1_000, 1, 250),
        ("burst", 12_500, 48, 2_500),
        ("saturation", 25_000, 384, 0),
    ] {
        let case = Case {
            name,
            input_us,
            burst,
            udp_us,
        };
        for run in 0..4 {
            for signal in if run % 2 == 0 {
                [false, true]
            } else {
                [true, false]
            } {
                trial(case, signal, Duration::from_millis(1250), run);
            }
        }
    }
}

#[test]
fn wake_racing_a_drain_and_disconnect_preserves_accepted_order() {
    let socket = UdpSocket::bind("127.0.0.1:0").unwrap();
    socket.set_read_timeout(Some(POLL)).unwrap();
    for signal in [CommandWake::default(), CommandWake::new()] {
        let sender = signal.clone();
        let (tx, rx) = mpsc::sync_channel(SLOTS);
        let producer = thread::spawn(move || {
            for seq in 0..2048 {
                tx.send(seq).unwrap();
                sender.notify();
                if seq % 32 == 0 {
                    thread::yield_now();
                }
            }
            drop(tx);
            sender.notify();
        });
        let mut expected = 0;
        'drain: loop {
            for _ in 0..BUDGET {
                match rx.try_recv() {
                    Ok(seq) => {
                        assert_eq!(seq, expected);
                        expected += 1;
                    }
                    Err(TryRecvError::Empty) => break,
                    Err(TryRecvError::Disconnected) => break 'drain,
                }
            }
            let error = signal.receive(&socket, &mut [0; 4], POLL).unwrap_err();
            assert!(matches!(
                error.kind(),
                ErrorKind::WouldBlock | ErrorKind::TimedOut | ErrorKind::Interrupted
            ));
        }
        producer.join().unwrap();
        assert_eq!(expected, 2048);
    }
}
