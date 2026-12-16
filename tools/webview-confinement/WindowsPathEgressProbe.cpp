// Disposable hosted Windows CI only. Tests WFP path-scoped outbound filters.
// Not a production browser sandbox or protection against arbitrary child execution.
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include <fwpmu.h>
#include <objbase.h>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <stdexcept>

static void require(bool success, const char* reason) {
    if (!success) throw std::runtime_error(reason);
}
static void win(DWORD result, const char* reason) {
    if (result != ERROR_SUCCESS) {
        std::fprintf(stderr, "%s: 0x%08lx\n", reason, static_cast<unsigned long>(result));
        throw std::runtime_error(reason);
    }
}
struct Socket {
    SOCKET value;
    Socket(int family, int type, int protocol) : value(socket(family, type, protocol)) {
        require(value != INVALID_SOCKET, "socket creation");
    }
    ~Socket() { closesocket(value); }
    Socket(const Socket&) = delete;
};
struct Handle {
    HANDLE value{};
    ~Handle() { if (value) CloseHandle(value); }
};
struct Engine {
    HANDLE value{};
    ~Engine() { if (value) FwpmEngineClose0(value); }
};
struct AppId {
    FWP_BYTE_BLOB* value{};
    ~AppId() { if (value) FwpmFreeMemory0(reinterpret_cast<void**>(&value)); }
};
static sockaddr_in endpoint(const char* ip, unsigned short port) {
    sockaddr_in addr{};
    addr.sin_family = AF_INET;
    addr.sin_port = htons(port);
    require(InetPtonA(AF_INET, ip, &addr.sin_addr) == 1, "IPv4 address");
    return addr;
}
static unsigned short listener(Socket& sock, const char* ip, unsigned short port = 0) {
    auto address = endpoint(ip, port);
    require(bind(sock.value, reinterpret_cast<sockaddr*>(&address), sizeof(address)) == 0, "IPv4 bind");
    require(listen(sock.value, 8) == 0, "listen");
    int size = sizeof(address);
    require(getsockname(sock.value, reinterpret_cast<sockaddr*>(&address), &size) == 0, "getsockname");
    return ntohs(address.sin_port);
}
static int probe_connect(int family, const sockaddr* address, int length) {
    Socket sock(family, SOCK_STREAM, IPPROTO_TCP);
    u_long nonblocking = 1;
    require(ioctlsocket(sock.value, FIONBIO, &nonblocking) == 0, "nonblocking probe");
    if (connect(sock.value, address, length) == 0) return 0;
    int error = WSAGetLastError();
    if (error != WSAEWOULDBLOCK) return error;
    fd_set writable, failed;
    FD_ZERO(&writable); FD_ZERO(&failed);
    FD_SET(sock.value, &writable); FD_SET(sock.value, &failed);
    timeval timeout{3,0};
    require(select(0, nullptr, &writable, &failed, &timeout) > 0, "connect did not return a policy result");
    int size = sizeof(error);
    require(getsockopt(sock.value, SOL_SOCKET, SO_ERROR, reinterpret_cast<char*>(&error), &size) == 0, "socket error");
    return error;
}
static int probe4(const char* ip, unsigned short port) {
    auto address = endpoint(ip, port);
    return probe_connect(AF_INET, reinterpret_cast<sockaddr*>(&address), sizeof(address));
}
static void blocked(int error, const char* reason) {
    if (error != WSAEACCES) {
        std::fprintf(stderr, "%s: Winsock result %d (expected WSAEACCES)\n", reason, error);
        throw std::runtime_error(reason);
    }
}
static void probe(unsigned short allowed, unsigned short denied, unsigned short ipv6) {
    require(probe4("127.0.0.1", allowed) == 0, "permitted gateway TCP");
    blocked(probe4("127.0.0.1", denied), "different loopback port");
    blocked(probe4("127.0.0.2", allowed), "different loopback IP");
    sockaddr_in6 six{};
    six.sin6_family = AF_INET6;
    six.sin6_port = htons(ipv6);
    six.sin6_addr = in6addr_loopback;
    blocked(probe_connect(AF_INET6, reinterpret_cast<sockaddr*>(&six), sizeof(six)), "IPv6");
    Socket udp(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
    auto address = endpoint("127.0.0.1", allowed);
    const char marker = 'x';
    // UDP can report successful local submission before WFP discards the
    // datagram. Parent verifies delivery at a live bound UDP canary.
    int sent = sendto(udp.value, &marker, 1, 0, reinterpret_cast<sockaddr*>(&address), sizeof(address));
    if (sent == SOCKET_ERROR) blocked(WSAGetLastError(), "UDP");
    else require(sent == 1, "UDP submission");
    std::puts("PASS: WFP exact loopback TCP allowed; other IPv4 address, port and IPv6 denied");
}
static FWPM_FILTER_CONDITION0 cond(const GUID& key, FWP_MATCH_TYPE match, FWP_DATA_TYPE type) {
    FWPM_FILTER_CONDITION0 c{};
    c.fieldKey = key; c.matchType = match; c.conditionValue.type = type;
    return c;
}
static void add_block(HANDLE engine, const GUID& sublayer, const GUID& layer,
                      FWPM_FILTER_CONDITION0* conditions, UINT32 count) {
    FWPM_FILTER0 filter{};
    filter.displayData.name = const_cast<wchar_t*>(L"Nooir disposable path egress probe");
    filter.layerKey = layer; filter.subLayerKey = sublayer;
    filter.weight.type = FWP_EMPTY;
    filter.numFilterConditions = count;
    filter.filterCondition = conditions;
    filter.action.type = FWP_ACTION_BLOCK;
    win(FwpmFilterAdd0(engine, &filter, nullptr, nullptr), "add WFP block");
}
static void install(Engine& engine, const std::wstring& executable, unsigned short port) {
    FWPM_SESSION0 session{};
    session.displayData.name = const_cast<wchar_t*>(L"Nooir disposable CI confinement probe");
    session.flags = FWPM_SESSION_FLAG_DYNAMIC;
    session.txnWaitTimeoutInMSec = 10000;
    win(FwpmEngineOpen0(nullptr, RPC_C_AUTHN_WINNT, nullptr, &session, &engine.value), "open WFP engine");
    AppId app;
    win(FwpmGetAppIdFromFileName0(executable.c_str(), &app.value), "path app ID");
    GUID sublayer{};
    require(SUCCEEDED(CoCreateGuid(&sublayer)), "create sublayer GUID");
    FWPM_SUBLAYER0 sub{};
    sub.subLayerKey = sublayer;
    sub.displayData.name = const_cast<wchar_t*>(L"Nooir disposable CI confinement sublayer");
    sub.weight = 0xffff;
    win(FwpmTransactionBegin0(engine.value, 0), "begin WFP transaction");
    try {
        win(FwpmSubLayerAdd0(engine.value, &sub, nullptr), "add WFP sublayer");
        FWPM_FILTER_CONDITION0 c[2]{};
        c[0] = cond(FWPM_CONDITION_ALE_APP_ID, FWP_MATCH_EQUAL, FWP_BYTE_BLOB_TYPE);
        c[0].conditionValue.byteBlob = app.value;
        c[1] = cond(FWPM_CONDITION_IP_REMOTE_ADDRESS, FWP_MATCH_NOT_EQUAL, FWP_UINT32);
        c[1].conditionValue.uint32 = 0x7f000001;
        add_block(engine.value, sublayer, FWPM_LAYER_ALE_AUTH_CONNECT_V4, c, 2);
        c[1] = cond(FWPM_CONDITION_IP_REMOTE_PORT, FWP_MATCH_NOT_EQUAL, FWP_UINT16);
        c[1].conditionValue.uint16 = port;
        add_block(engine.value, sublayer, FWPM_LAYER_ALE_AUTH_CONNECT_V4, c, 2);
        c[1] = cond(FWPM_CONDITION_IP_PROTOCOL, FWP_MATCH_NOT_EQUAL, FWP_UINT8);
        c[1].conditionValue.uint8 = IPPROTO_TCP;
        add_block(engine.value, sublayer, FWPM_LAYER_ALE_AUTH_CONNECT_V4, c, 2);
        add_block(engine.value, sublayer, FWPM_LAYER_ALE_AUTH_CONNECT_V6, c, 1);
        win(FwpmTransactionCommit0(engine.value), "commit WFP blocks");
    } catch (...) {
        FwpmTransactionAbort0(engine.value);
        throw;
    }
}
static void child(const std::wstring& executable, unsigned short allowed,
                  unsigned short denied, unsigned short ipv6) {
    // Ensure timeout cannot leave a running test process after policies close.
    Handle job{CreateJobObjectW(nullptr, nullptr)};
    require(job.value != nullptr, "create child job");
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION limit{};
    limit.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
    require(SetInformationJobObject(job.value, JobObjectExtendedLimitInformation, &limit, sizeof(limit)), "configure child job");
    std::wstring command = L"\"" + executable + L"\" --probe " + std::to_wstring(allowed)
        + L" " + std::to_wstring(denied) + L" " + std::to_wstring(ipv6);
    STARTUPINFOW si{}; si.cb = sizeof(si);
    PROCESS_INFORMATION pi{};
    require(CreateProcessW(executable.c_str(), command.data(), nullptr, nullptr, FALSE,
        CREATE_SUSPENDED, nullptr, nullptr, &si, &pi), "launch child suspended");
    Handle process{pi.hProcess}, thread{pi.hThread};
    if (!AssignProcessToJobObject(job.value, process.value)) {
        TerminateProcess(process.value, 1); throw std::runtime_error("assign child job");
    }
    require(ResumeThread(thread.value) != static_cast<DWORD>(-1), "resume child");
    require(WaitForSingleObject(process.value, 30000) == WAIT_OBJECT_0, "child deadline");
    DWORD code = 1;
    require(GetExitCodeProcess(process.value, &code) && code == 0, "child probe failed");
}
int wmain(int argc, wchar_t** argv) {
    try {
        wchar_t ci[16]{};
        require(GetEnvironmentVariableW(L"GITHUB_ACTIONS", ci, 16) == 4 && std::wstring(ci) == L"true", "CI only");
        WSADATA data{};
        require(WSAStartup(MAKEWORD(2,2), &data) == 0, "WSAStartup");
        if (argc == 5 && std::wstring(argv[1]) == L"--probe") {
            probe(static_cast<unsigned short>(_wtoi(argv[2])), static_cast<unsigned short>(_wtoi(argv[3])),
                  static_cast<unsigned short>(_wtoi(argv[4])));
            return 0;
        }
        require(argc == 1, "unexpected arguments");
        wchar_t self[MAX_PATH]{};
        DWORD n = GetModuleFileNameW(nullptr,self,MAX_PATH);
        require(n > 0 && n < MAX_PATH, "own path");
        // Only the unique, newly copied test executable is filtered.
        std::wstring path(self);
        path = path.substr(0, path.find_last_of(L"\\") + 1) + L"nooir-wfp-child-" +
            std::to_wstring(GetCurrentProcessId()) + L".exe";
        require(CopyFileW(self,path.c_str(),TRUE), "copy isolated probe");
        try {
            Socket good(AF_INET, SOCK_STREAM, IPPROTO_TCP), wrongPort(AF_INET, SOCK_STREAM, IPPROTO_TCP);
            Socket wrongIp(AF_INET, SOCK_STREAM, IPPROTO_TCP), six(AF_INET6, SOCK_STREAM, IPPROTO_TCP);
            auto allowed = listener(good,"127.0.0.1");
            auto denied = listener(wrongPort,"127.0.0.1");
            listener(wrongIp,"127.0.0.2",allowed);
            sockaddr_in6 addr{}; addr.sin6_family = AF_INET6; addr.sin6_addr = in6addr_loopback;
            require(bind(six.value,reinterpret_cast<sockaddr*>(&addr),sizeof(addr)) == 0, "IPv6 bind");
            require(listen(six.value,8) == 0, "IPv6 listen");
            int size=sizeof(addr);
            require(getsockname(six.value,reinterpret_cast<sockaddr*>(&addr),&size) == 0, "IPv6 getsockname");
            Socket udpCanary(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
            auto udpAddress = endpoint("127.0.0.1", allowed);
            require(bind(udpCanary.value, reinterpret_cast<sockaddr*>(&udpAddress), sizeof(udpAddress)) == 0,
                "bind UDP canary");
            auto udpReady = [&](long seconds) {
                fd_set readable; FD_ZERO(&readable); FD_SET(udpCanary.value, &readable);
                timeval timeout{seconds,0};
                int result = select(0,&readable,nullptr,nullptr,&timeout);
                require(result != SOCKET_ERROR, "UDP canary select");
                return result > 0;
            };
            Engine engine;
            install(engine,path,allowed);
            child(path,allowed,denied,ntohs(addr.sin6_port));
            require(!udpReady(2), "blocked child UDP reached live canary");
            // Positive control: the same UDP port must receive an unfiltered
            // parent's marker. This proves the canary itself was functional.
            Socket udpParent(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
            const char control = 'p';
            require(sendto(udpParent.value,&control,1,0,reinterpret_cast<sockaddr*>(&udpAddress),sizeof(udpAddress)) == 1,
                "parent UDP control send");
            require(udpReady(2), "parent UDP control missing");
            char part{};
            require(recv(udpCanary.value,&part,1,0) == 1 && part == control, "unexpected UDP canary payload");
            std::puts("PASS: child UDP datagram dropped while parent control delivered");
            // Parent remains outside the path-scoped rule.
            require(probe4("127.0.0.1",denied) == 0, "parent network changed");
        } catch (...) { DeleteFileW(path.c_str()); throw; }
        require(DeleteFileW(path.c_str()), "remove copied probe");
        WSACleanup();
        std::puts("PASS: disposable dynamic WFP policy and unaffected parent");
        return 0;
    } catch (const std::exception& e) {
        std::fprintf(stderr, "WFP probe failed: %s\n", e.what()); return 1;
    }
}
