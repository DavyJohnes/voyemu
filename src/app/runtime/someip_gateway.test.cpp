#include "someip_gateway.hpp"
#include "someip_e2e.hpp"
#include <cassert>
#include <iostream>
#include <set>
#include <vector>
using namespace voyemu;
namespace {
using Bytes = std::vector<std::uint8_t>;
const std::array<std::uint8_t, 6> guest_mac{0x02, 0x00, 0x00, 0x00, 0x00, 0x22};
const std::array<std::uint8_t, 4> guest_ip{172, 16, 112, 30}, gateway_ip{172, 16, 112, 10},
        group{239, 5, 1, 2};

void put(Bytes &out, std::uint64_t value, unsigned bytes) {
    for (unsigned i = 0; i < bytes; ++i) {
        out.push_back(static_cast<std::uint8_t>(value >> (8 * (bytes - 1 - i))));
    }
}

std::uint64_t get(const Bytes &in, std::size_t at, unsigned bytes) {
    std::uint64_t value = 0;

    for (unsigned i = 0; i < bytes; ++i) {
        value = (value << 8) | in.at(at + i);
    }

    return value;
}

Bytes ethernet(unsigned vlan, std::uint16_t type, const Bytes &payload, bool broadcast) {
    Bytes out;

    for (unsigned i = 0; i < 6; ++i) {
        out.push_back(broadcast ? 0xff : SomeipGateway::mac[i]);
    }

    out.insert(out.end(), guest_mac.begin(), guest_mac.end());
    put(out, 0x8100, 2);
    put(out, vlan, 2);
    put(out, type, 2);
    out.insert(out.end(), payload.begin(), payload.end());

    return out;
}

Bytes udp(const std::array<std::uint8_t, 4> &to, std::uint16_t source_port, std::uint16_t port,
          const Bytes &message) {
    Bytes ip{0x45, 0};

    put(ip, 28 + message.size(), 2);
    ip.insert(ip.end(), {0, 0, 0x40, 0, 1, 17, 0, 0});
    ip.insert(ip.end(), guest_ip.begin(), guest_ip.end());
    ip.insert(ip.end(), to.begin(), to.end());
    put(ip, source_port, 2);
    put(ip, port, 2);
    put(ip, 8 + message.size(), 2);
    put(ip, 0, 2);
    ip.insert(ip.end(), message.begin(), message.end());

    return ethernet(12, 0x0800, ip, false);
}

// The guest's someipd: an SD message from 172.16.112.30:30490.
Bytes sd(const std::array<std::uint8_t, 4> &to, const Bytes &entries, const Bytes &options) {
    Bytes body{0xc0, 0, 0, 0};

    put(body, entries.size(), 4);
    body.insert(body.end(), entries.begin(), entries.end());
    put(body, options.size(), 4);
    body.insert(body.end(), options.begin(), options.end());
    Bytes message;
    put(message, 0xffff8100, 4);
    put(message, 8 + body.size(), 4);
    put(message, 0x00000001, 4);
    put(message, 0x01010200, 4);
    message.insert(message.end(), body.begin(), body.end());

    return udp(to, 30490, 30490, message);
}

// A SOME/IP REQUEST from the guest's client 0x1234, session 0x42, port 50101.
Bytes request(std::uint16_t service, std::uint16_t method) {
    Bytes message;

    put(message, service, 2);
    put(message, method, 2);
    put(message, 8, 4);
    put(message, 0x1234, 2);
    put(message, 0x42, 2);
    message.insert(message.end(), {1, 1, 0x00, 0x00});

    return udp(gateway_ip, 50101, SomeipGateway::event_port, message);
}

Bytes entry(std::uint8_t type, std::uint16_t service, std::uint32_t ttl, std::uint16_t group,
            unsigned options) {
    Bytes out{type, 0, 0, static_cast<std::uint8_t>(options << 4)};

    put(out, service, 2);
    put(out, 1, 2);
    out.push_back(1);
    put(out, ttl, 3);
    put(out, 0, 2);
    put(out, group, 2);

    return out;
}

std::vector<Bytes> drain(SomeipGateway &gateway, SomeipGateway::Clock::time_point now) {
    std::vector<Bytes> out;
    Bytes frame;

    while (gateway.next(frame, now)) {
        out.push_back(frame);
    }

    return out;
}

// UDP payload of a VLAN 12 frame: SOME/IP header at 18 + 20 + 8.
Bytes udp_payload(const Bytes &frame) {
    return Bytes(frame.begin() + 46, frame.end());
}

void verify_cyclic_offers(const std::vector<Bytes> &frames, const SomeipContract &contract,
                          std::size_t expected_frames) {
    assert(frames.size() == expected_frames);
    std::set<std::pair<unsigned, unsigned>> offered;

    for (const auto &frame : frames) {
        const auto vlan = get(frame, 14, 2) & 0xfff;
        const auto sd = udp_payload(frame);
        const auto entries = get(sd, 20, 4);
        assert(frame.size() <= 1518 && get(frame, 20, 2) + 18 == frame.size());
        assert(get(frame, 34, 4) == 0xef050102 && get(frame, 40, 2) == 30490);
        assert(get(sd, 0, 4) == 0xffff8100 && sd[16] == 0x80 && entries && entries % 16 == 0);
        assert(get(sd, 24 + entries, 4) == 12 && get(sd, 28 + entries, 4) == 0x00090400 &&
               get(sd, 32 + entries, 4) == (0xac10000a | ((100 + vlan) << 8)) &&
               get(sd, 38 + entries, 2) == 30501);

        for (std::size_t at = 24; at < 24 + entries; at += 16) {
            const auto service = get(sd, at + 4, 2);
            assert(sd[at] == 1 && get(sd, at + 1, 3) == 0x10 && get(sd, at + 6, 2) == 1 &&
                   sd[at + 8] == 1 && get(sd, at + 9, 3) == 5 && get(sd, at + 12, 4) == 1);
            assert(offered.emplace(vlan, service).second);
        }
    }

    assert(offered.size() == contract.services.size());

    for (const auto &service : contract.services) {
        assert(offered.contains({service.vlan, service.id}));
    }
}

void pending_notification_freshness(const SomeipService &driving) {
    using namespace std::chrono_literals;
    const auto t0 = SomeipGateway::Clock::time_point{} + 10s;
    SomeipGateway gateway(SomeipContract{{driving}});
    verify_cyclic_offers(drain(gateway, t0), SomeipContract{{driving}}, 1);

    Bytes endpoint{0, 9, 4, 0};
    endpoint.insert(endpoint.end(), guest_ip.begin(), guest_ip.end());
    endpoint.insert(endpoint.end(), {0, 17});
    put(endpoint, 50101, 2);
    const auto subscribe = [&](unsigned ttl, SomeipGateway::Clock::time_point at) {
        gateway.receive(sd(gateway_ip, entry(0x06, 0x2000, ttl, 0x2000, 1), endpoint), at);
    };
    const auto set_speed = [&](unsigned raw) {
        gateway.apply({{"map_sha256", passion_map_sha256}, {"raw_oem", {{"VehicleSpeed", raw}}}});
    };
    const auto verify_speed = [](const Bytes &frame, unsigned value, unsigned counter) {
        const auto msg = udp_payload(frame);
        assert(get(msg, 0, 4) == 0x20008001);
        assert(get(msg, 16 + 12, 4) == counter && get(msg, 16 + 32, 4) == value);
        assert(someip_e2e_p07_valid(std::span(msg).subspan(16), 0x20008001));
    };

    // An initial notification still waiting in the queue expires with its subscriber.
    set_speed(53700);
    subscribe(1, t0);
    Bytes first;
    assert(gateway.next(first, t0) && udp_payload(first)[24] == 7);
    assert(gateway.subscriptions() == 1);
    verify_cyclic_offers(drain(gateway, t0 + 1s), SomeipContract{{driving}}, 1);
    assert(gateway.subscriptions() == 0);

    // Release and re-subscribe at the same endpoint while an older notification is pending.
    subscribe(5, t0 + 1s);
    assert(gateway.next(first, t0 + 1s) && udp_payload(first)[24] == 7);
    subscribe(0, t0 + 1050ms);
    set_speed(56400);
    subscribe(5, t0 + 1050ms);
    auto frames = drain(gateway, t0 + 1050ms);
    assert(frames.size() == 2 && udp_payload(frames.front())[24] == 7);
    verify_speed(frames.back(), 56400, 0);

    // Unsent updates supersede each other, and no E2E counter is spent on discarded states.
    set_speed(53700);
    set_speed(56400);
    set_speed(54000);
    frames = drain(gateway, t0 + 1300ms);
    assert(frames.size() == 1);
    verify_speed(frames.front(), 54000, 1);

    // Refresh still acknowledges before the fresh notification of the retained subscription.
    set_speed(53700);
    subscribe(5, t0 + 1350ms);
    frames = drain(gateway, t0 + 1350ms);
    assert(frames.size() == 2 && udp_payload(frames.front())[24] == 7);
    verify_speed(frames.back(), 53700, 2);

    // If the cap evicts a pending notification, the next change can schedule the stream again.
    set_speed(56400);

    for (unsigned i = 0; i < 1024; ++i) {
        gateway.receive(sd(group, entry(0x00, 0x2000, 3, 0, 0), {}), t0 + 1350ms);
    }

    set_speed(54000);
    frames = drain(gateway, t0 + 1350ms);
    assert(frames.size() == 1024);
    const auto event = std::find_if(frames.begin(), frames.end(), [](const Bytes &frame) {
        return get(frame, 46, 4) == 0x20008001;
    });
    assert(event != frames.end());
    verify_speed(*event, 54000, 3);
}

void queued_discovery_fairness(const SomeipService &driving) {
    using namespace std::chrono_literals;
    const auto t0 = SomeipGateway::Clock::time_point{} + 10s;
    SomeipGateway gateway(SomeipContract{{driving}});
    (void)drain(gateway, t0);
    gateway.apply({{"map_sha256", passion_map_sha256}, {"raw_oem", {{"VehicleSpeed", 53700}}}});

    Bytes endpoint{0, 9, 4, 0};
    endpoint.insert(endpoint.end(), guest_ip.begin(), guest_ip.end());
    endpoint.insert(endpoint.end(), {0, 17});
    put(endpoint, 50101, 2);
    const auto subscribe = entry(0x06, 0x2000, 5, 0x2000, 1);
    gateway.receive(sd(gateway_ip, subscribe, endpoint), t0);
    const auto started = drain(gateway, t0);
    assert(started.size() == 2 && udp_payload(started.front())[24] == 7 &&
           get(started.back(), 46, 4) == 0x20008001);

    // At one outgoing slot per 3 ms, these unicast SD replies alone span 720 ms.
    const auto now = t0 + 1s;
    const auto find = sd(group, entry(0x00, 0x2000, 5, 1, 0), {});

    for (unsigned i = 0; i < 240; ++i) {
        gateway.receive(find, now);
    }

    ++endpoint.back(); // A new subscription at UDP port 50102.
    gateway.receive(sd(gateway_ip, subscribe, endpoint), now);
    gateway.receive(find, now);

    Bytes first, second;
    assert(gateway.next(first, now) && get(first, 46, 4) == 0xffff8100);
    assert(gateway.next(second, now + 3ms) && get(second, 46, 4) == 0x20008001 &&
           get(second, 40, 2) == 50101);
    assert(someip_e2e_p07_valid(std::span(second).subspan(62), 0x20008001));

    // Control answers keep their FIFO order; the new endpoint's initial event follows its ACK.
    std::vector<unsigned> discovery;
    bool new_endpoint_event = false;

    for (const auto &frame : drain(gateway, now + 6ms)) {
        const auto message = udp_payload(frame);

        if (get(message, 0, 4) == 0xffff8100) {
            discovery.push_back(message[24] == 7 ? 7 : message[16] == 0xc0 ? 1 : 0);
        } else if (get(frame, 40, 2) == 50102) {
            assert(!new_endpoint_event && discovery.size() >= 240 && discovery[239] == 7);
            new_endpoint_event = true;
        }
    }

    std::vector<unsigned> expected(239, 1);
    expected.insert(expected.end(), {7, 1, 0});
    assert(discovery == expected && new_endpoint_event);
}

void cyclic_offer_load(const SomeipService &driving) {
    auto fixture = [](unsigned vlan, std::uint16_t id) {
        return SomeipService{.name = "synthetic", .vlan = vlan, .id = id, .minor = 1};
    };
    SomeipContract busy{{driving}};
    constexpr std::array<unsigned, 5> services{24, 24, 15, 21, 4};
    std::uint16_t id = 0x4000;

    for (unsigned i = 0; i < services.size(); ++i) {
        for (unsigned count = (i == 2 ? 1 : 0); count < services[i]; ++count) {
            busy.services.push_back(fixture(10 + i, id++));
        }
    }

    assert(busy.services.size() == 88);
    const auto now = SomeipGateway::Clock::now();
    using namespace std::chrono_literals;
    SomeipGateway discovery(busy);
    verify_cyclic_offers(drain(discovery, now), busy, 5);
    assert(drain(discovery, now + 999ms).empty());
    verify_cyclic_offers(drain(discovery, now + 1s), busy, 5);

    SomeipContract oversized;

    for (std::uint16_t sid = 1000; sid < 1100; ++sid) {
        oversized.services.push_back(fixture(12, sid));
    }

    SomeipGateway mtu(oversized);
    verify_cyclic_offers(drain(mtu, now), oversized, 2);

    // A TAP serving one slot roughly every 55 ms must see both new state values before
    // the OEM's 500 ms notification deadline even with all cyclic offers enabled.
    SomeipGateway paced(busy);
    Bytes endpoint{0, 9, 4, 0};
    endpoint.insert(endpoint.end(), guest_ip.begin(), guest_ip.end());
    endpoint.insert(endpoint.end(), {0, 17});
    put(endpoint, 50101, 2);
    const auto subscribe = sd(gateway_ip, entry(0x06, 0x2000, 5, 0x2000, 1), endpoint);
    paced.receive(sd(group, entry(0x00, 0x2000, 3, 0, 0), {}), now);
    paced.receive(subscribe, now);
    Bytes frame;
    assert(paced.next(frame, now) && get(frame, 34, 4) == 0xac10701e &&
           udp_payload(frame)[24] == 1 && get(udp_payload(frame), 20, 4) == 16);
    assert(paced.next(frame, now) && udp_payload(frame)[24] == 7);

    unsigned patched = 0;
    std::array<int, 2> start_ms{}, observed_ms{};

    for (int elapsed = 55; elapsed < 8000; elapsed += 55) {
        const auto tick = now + std::chrono::milliseconds(elapsed);

        if (elapsed == 4015) {
            paced.receive(subscribe, tick);
        }

        if (patched < 2 && elapsed >= (patched ? 6000 : 1000)) {
            start_ms[patched] = elapsed;
            const auto wire = patched == 0 ? 53700 : 56400;
            paced.apply(
                    {{"map_sha256", passion_map_sha256}, {"raw_oem", {{"VehicleSpeed", wire}}}});
            ++patched;
        }

        if (!paced.next(frame, tick)) {
            continue;
        }

        const auto message = udp_payload(frame);

        if (get(message, 0, 4) != 0x20008001) {
            continue;
        }

        const Bytes payload(message.begin() + 16, message.end());
        assert(someip_e2e_p07_valid(payload, 0x20008001));
        const auto value = get(payload, 32, 4);

        for (std::size_t i = 0; i < observed_ms.size(); ++i) {
            if (!observed_ms[i] && value == (i == 0 ? 53700 : 56400)) {
                observed_ms[i] = elapsed;
            }
        }
    }

    for (std::size_t i = 0; i < observed_ms.size(); ++i) {
        assert(observed_ms[i] >= start_ms[i] && observed_ms[i] - start_ms[i] <= 500);
    }
}
} // namespace

int main() try {
    const auto contract = someip_contract(Json::parse(R"({"schema":1,"services":[
        {"name":"VehicleDrivingInfo","vlan":12,"service":8192,"instance":1,"major":1,"minor":1,"events":[
          {"name":"Notify_f_VehicleDrivingInform","event":32769,"eventgroups":[8192],"bytes":40,"e2e":true,
           "fields":[{"name":"VehicleDrivingInfo.Notify_f_VehicleDrivingInform.VehicleInform.E2E_Header.E2E_Counter","offset":12,"bytes":4},
             {"name":"VehicleSpeed","offset":32,"bytes":4}]}],"methods":[
          {"name":"Get_f_VehicleDrivingInform","method":1,"bytes":20,
           "fields":[{"name":"VehicleSpeed","offset":12,"bytes":4}]}]},
        {"name":"VI_MN_VehicleModeManager","vlan":14,"service":16384,"instance":1,"major":1,"events":[
          {"name":"NotifyCycle_f_PowerMode_VMM","event":32771,"eventgroups":[16384],"bytes":2,"e2e":false,
           "fields":[{"name":"PowerMode","offset":0,"bytes":1}]}],"methods":[]}]})"));
    auto state = [](std::uint64_t speed) {
        return Json{{"map_sha256", passion_map_sha256},
                    {"raw_oem",
                     {{"VehicleSpeed", speed},
                      {"VehicleDrivingInfo.Notify_f_VehicleDrivingInform.VehicleInform.E2E_Header."
                       "E2E_Counter",
                       77},
                      {"Unrelated", 1}}}};
    };

    assert(someip_contract(someip_contract_json(contract)).services.size() == 2);
    pending_notification_freshness(contract.services.front());
    queued_discovery_fairness(contract.services.front());
    cyclic_offer_load(contract.services.front());
    SomeipGateway gateway(contract);
    auto now = SomeipGateway::Clock::now();

    // Cyclic multicast offers, one per VLAN, from 172.16.1XX.10 to 239.5.1.2:30490.
    auto frames = drain(gateway, now);
    assert(frames.size() == 2);
    assert(get(frames[0], 0, 3) == 0x01005e && get(frames[0], 14, 2) == (5 << 13 | 12) &&
           get(frames[0], 30, 4) == 0xac10700a && get(frames[0], 34, 4) == 0xef050102);
    auto offer = udp_payload(frames[0]);
    assert(get(offer, 0, 4) == 0xffff8100 && offer[16] == 0x80 && get(offer, 20, 4) == 16 &&
           offer[24] == 0x01 && get(offer, 28, 2) == 0x2000 && get(offer, 33, 3) == 5);
    assert(get(offer, 36, 4) == 1);                  // OEM service descriptor requests v1.1.
    assert(get(udp_payload(frames[1]), 36, 4) == 0); // A legacy pin defaults to v1.0.
    assert(get(offer, 40, 4) == 12 && get(offer, 44, 4) == 0x00090400 &&
           get(offer, 48, 4) == 0xac10700a && get(offer, 54, 2) == SomeipGateway::event_port);
    assert(drain(gateway, now).empty());

    // ARP for the gateway on VLAN 12 is answered with its MAC.
    Bytes arp{0, 1, 8, 0, 6, 4, 0, 1};
    arp.insert(arp.end(), guest_mac.begin(), guest_mac.end());
    arp.insert(arp.end(), guest_ip.begin(), guest_ip.end());
    arp.insert(arp.end(), 6, 0);
    arp.insert(arp.end(), gateway_ip.begin(), gateway_ip.end());
    gateway.receive(ethernet(12, 0x0806, arp, true), now);
    frames = drain(gateway, now);
    assert(frames.size() == 1 && get(frames[0], 16, 2) == 0x0806 && get(frames[0], 24, 2) == 2 &&
           Bytes(frames[0].begin() + 26, frames[0].begin() + 32) ==
                   Bytes(SomeipGateway::mac.begin(), SomeipGateway::mac.end()) &&
           get(frames[0], 0, 6) == 0x020000000022);

    // FindService gets a unicast offer back to the finder's SD port.
    gateway.receive(sd(group, entry(0x00, 0x2000, 3, 0, 0), {}), now);
    frames = drain(gateway, now);
    assert(frames.size() == 1 && get(frames[0], 34, 4) == 0xac10701e &&
           udp_payload(frames[0])[16] == 0xc0 && get(frames[0], 0, 6) == 0x020000000022);
    assert(get(udp_payload(frames[0]), 36, 4) == 1);

    // SubscribeEventgroup with the client's UDP endpoint: ACK, then the initial notification.
    Bytes endpoint{0x00, 0x09, 0x04, 0x00};
    endpoint.insert(endpoint.end(), guest_ip.begin(), guest_ip.end());
    endpoint.insert(endpoint.end(), {0x00, 0x11});
    put(endpoint, 50101, 2);
    assert(gateway.apply(state(53400)) == 1);
    gateway.receive(sd(gateway_ip, entry(0x06, 0x2000, 5, 0x2000, 1), endpoint), now);
    frames = drain(gateway, now);
    assert(frames.size() == 2 && gateway.subscriptions() == 1);
    const auto ack = udp_payload(frames[0]);
    assert(ack[24] == 0x07 && get(ack, 33, 3) == 5 && get(ack, 38, 2) == 0x2000);
    const auto event = udp_payload(frames[1]);
    assert(get(frames[1], 38, 2) == SomeipGateway::event_port && get(frames[1], 40, 2) == 50101);
    assert(get(event, 0, 2) == 0x2000 && get(event, 2, 2) == 0x8001 && get(event, 4, 4) == 48 &&
           event[13] == 1 && event[14] == 0x02);
    Bytes payload(event.begin() + 16, event.end());
    assert(payload.size() == 40 && someip_e2e_p07_valid(payload, 0x20008001) &&
           get(payload, 12, 4) == 0 && get(payload, 32, 4) == 53400);

    // A change is sent at once with the next E2E counter; an unknown group is refused.
    assert(gateway.apply(state(56000)) == 1 && gateway.apply(state(56000)) == 0);
    frames = drain(gateway, now);
    payload.assign(frames.at(0).begin() + 62, frames.at(0).end());
    assert(frames.size() == 1 && get(payload, 12, 4) == 1 && get(payload, 32, 4) == 56000 &&
           someip_e2e_p07_valid(payload, 0x20008001));
    gateway.receive(sd(gateway_ip, entry(0x06, 0x2000, 5, 0x2001, 1), endpoint), now);
    frames = drain(gateway, now);
    assert(frames.size() == 1 && get(udp_payload(frames[0]), 33, 3) == 0);

    // A getter request is answered from the same state to the requester's port with its client and
    // session; an unknown method gets E_UNKNOWN_METHOD, another VLAN's service no answer.
    gateway.receive(request(0x2000, 1), now);
    frames = drain(gateway, now);
    assert(frames.size() == 1 && get(frames[0], 38, 2) == SomeipGateway::event_port &&
           get(frames[0], 40, 2) == 50101 && get(frames[0], 0, 6) == 0x020000000022);
    auto response = udp_payload(frames[0]);
    assert(get(response, 0, 4) == 0x20000001 && get(response, 4, 4) == 28 &&
           get(response, 8, 4) == 0x12340042 && get(response, 12, 4) == 0x01018000 &&
           response.size() == 36 && get(response, 28, 4) == 56000);
    gateway.receive(request(0x2000, 9), now);
    frames = drain(gateway, now);
    response = udp_payload(frames.at(0));
    assert(frames.size() == 1 && get(response, 2, 2) == 9 && get(response, 4, 4) == 8 &&
           get(response, 12, 4) == 0x01018103);
    gateway.receive(request(0x4000, 1), now);
    assert(drain(gateway, now).empty());

    // Cyclic notifications follow the period; the subscription lapses after its TTL.
    frames = drain(gateway, now + std::chrono::milliseconds(250));
    assert(frames.size() == 1 && get(udp_payload(frames[0]), 2, 2) == 0x8001);
    frames = drain(gateway, now + std::chrono::seconds(6));
    assert(gateway.subscriptions() == 0 && frames.size() == 2);

    // Another station's offer of a gateway service, as the Android someipd offers its own in the
    // car: the gateway drops the subscription, stops offering and answering it while the offer
    // lives, and keeps its other services.
    auto later = now + std::chrono::seconds(7);
    gateway.receive(sd(gateway_ip, entry(0x06, 0x2000, 30, 0x2000, 1), endpoint), later);
    frames = drain(gateway, later);
    assert(frames.size() == 4 && gateway.subscriptions() == 1);
    assert(udp_payload(frames[0])[24] == 7 && get(udp_payload(frames[1]), 0, 4) == 0x20008001);
    gateway.receive(sd(group, entry(0x01, 0x2000, 3, 0, 1), endpoint), later);
    assert(gateway.subscriptions() == 0);
    frames = drain(gateway, later + std::chrono::seconds(1));
    assert(frames.size() == 1 && get(frames[0], 14, 2) == (7 << 13 | 14));
    gateway.receive(sd(group, entry(0x00, 0x2000, 3, 0, 0), {}), later);
    gateway.receive(sd(gateway_ip, entry(0x06, 0x2000, 5, 0x2000, 1), endpoint), later);
    gateway.receive(request(0x2000, 1), later);
    assert(drain(gateway, later).empty() && gateway.subscriptions() == 0);
    // StopOffer ends the yield at once; an expired offer ends it too.
    gateway.receive(sd(group, entry(0x01, 0x2000, 0, 0, 1), endpoint), later);
    gateway.receive(sd(group, entry(0x00, 0x2000, 3, 0, 0), {}), later);
    assert(drain(gateway, later).size() == 1);
    gateway.receive(sd(group, entry(0x01, 0x2000, 3, 0, 1), endpoint), later);
    gateway.receive(request(0x2000, 1), later + std::chrono::seconds(2));
    frames = drain(gateway, later + std::chrono::seconds(2));
    assert(frames.size() == 1 && get(frames[0], 14, 2) == (7 << 13 | 14));
    gateway.receive(request(0x2000, 1), later + std::chrono::seconds(4));
    frames = drain(gateway, later + std::chrono::seconds(4));
    assert(frames.size() == 3 && get(udp_payload(frames[0]), 0, 4) == 0x20000001);
    // Only a Passion catalogue state is applied.
    auto other = state(1);
    other["map_sha256"] = qinggan09_map_sha256;
    bool refused = false;

    try {
        gateway.apply(other);
    } catch (const std::exception &) {
        refused = true;
    }

    assert(refused);
    // Frames for other VLANs, untagged frames and garbage are ignored.
    gateway.receive(Bytes(10, 0), now);
    gateway.receive(Bytes(64, 0xff), now);
    std::cout << "SOME/IP gateway: ARP, SD offer/subscribe/ack, E2E notifications and getters\n";

    return 0;
} catch (const std::exception &error) {
    std::cerr << error.what() << '\n';

    return 1;
}
