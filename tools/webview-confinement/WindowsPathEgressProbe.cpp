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
#include <filesystem>
#include <memory>
#include <vector>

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
    void close() { if (value) { win(FwpmEngineClose0(value), "close WFP engine"); value = nullptr; } }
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

// Stable IDs let the privileged service update and remove persistent policy
// after a restart. The production service must own these IDs exclusively.
static const GUID POLICY_PROVIDER_KEY =
    {0x8e6d3411,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}};
static const GUID POLICY_SUBLAYER_KEY =
    {0x8e6d3412,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}};
static const GUID POLICY_FILTER_KEYS[8] = {
    {0x8e6d3413,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3414,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3415,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3416,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3417,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3418,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d3419,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}},
    {0x8e6d341a,0x69ac,0x4b39,{0x91,0x24,0x4a,0xf0,0x27,0xc4,0x10,0x52}}
};

static void add_persistent_block(HANDLE engine, const GUID& key,
                                 FWPM_FILTER_CONDITION0* conditions, UINT32 count,
                                 const GUID& layer) {
    FWPM_FILTER0 filter{};
    filter.filterKey = key;
    filter.displayData.name = const_cast<wchar_t*>(L"Nooir persistent path egress probe");
    filter.flags = FWPM_FILTER_FLAG_PERSISTENT;
    filter.providerKey = const_cast<GUID*>(&POLICY_PROVIDER_KEY);
    filter.layerKey = layer;
    filter.subLayerKey = POLICY_SUBLAYER_KEY;
    filter.weight.type = FWP_EMPTY;
    filter.numFilterConditions = count;
    filter.filterCondition = conditions;
    filter.action.type = FWP_ACTION_BLOCK;
    win(FwpmFilterAdd0(engine, &filter, nullptr, nullptr), "add persistent WFP block");
}

static void delete_filter(HANDLE engine, const GUID& key) {
    DWORD result = FwpmFilterDeleteByKey0(engine, &key);
    if (result != FWP_E_FILTER_NOT_FOUND) win(result, "delete persistent WFP filter");
}

static void cleanup_persistent() {
    Engine engine;
    FWPM_SESSION0 session{};
    win(FwpmEngineOpen0(nullptr, RPC_C_AUTHN_WINNT, nullptr, &session, &engine.value),
        "open persistent cleanup engine");
    win(FwpmTransactionBegin0(engine.value, 0), "begin persistent cleanup");
    try {
        for (const auto& key : POLICY_FILTER_KEYS) delete_filter(engine.value, key);
        DWORD sub = FwpmSubLayerDeleteByKey0(engine.value, &POLICY_SUBLAYER_KEY);
        if (sub != FWP_E_SUBLAYER_NOT_FOUND) win(sub, "delete persistent WFP sublayer");
        DWORD provider = FwpmProviderDeleteByKey0(engine.value, &POLICY_PROVIDER_KEY);
        if (provider != FWP_E_PROVIDER_NOT_FOUND) win(provider, "delete persistent WFP provider");
        win(FwpmTransactionCommit0(engine.value), "commit persistent cleanup");
    } catch (...) {
        FwpmTransactionAbort0(engine.value);
        throw;
    }
}

static void add_persistent_app_rules(HANDLE engine, FWP_BYTE_BLOB* app,
                                     unsigned short port, const GUID* keys) {
    FWPM_FILTER_CONDITION0 c[2]{};
    c[0] = cond(FWPM_CONDITION_ALE_APP_ID, FWP_MATCH_EQUAL, FWP_BYTE_BLOB_TYPE);
    c[0].conditionValue.byteBlob = app;
    c[1] = cond(FWPM_CONDITION_IP_REMOTE_ADDRESS, FWP_MATCH_NOT_EQUAL, FWP_UINT32);
    c[1].conditionValue.uint32 = 0x7f000001;
    add_persistent_block(engine, keys[0], c, 2,
        FWPM_LAYER_ALE_AUTH_CONNECT_V4);
    c[1] = cond(FWPM_CONDITION_IP_REMOTE_PORT, FWP_MATCH_NOT_EQUAL, FWP_UINT16);
    c[1].conditionValue.uint16 = port;
    add_persistent_block(engine, keys[1], c, 2,
        FWPM_LAYER_ALE_AUTH_CONNECT_V4);
    c[1] = cond(FWPM_CONDITION_IP_PROTOCOL, FWP_MATCH_NOT_EQUAL, FWP_UINT8);
    c[1].conditionValue.uint8 = IPPROTO_TCP;
    add_persistent_block(engine, keys[2], c, 2,
        FWPM_LAYER_ALE_AUTH_CONNECT_V4);
    add_persistent_block(engine, keys[3], c, 1,
        FWPM_LAYER_ALE_AUTH_CONNECT_V6);
}

static void replace_persistent_policy(HANDLE engine, FWP_BYTE_BLOB* app, FWP_BYTE_BLOB* helper, unsigned short port) {
    require(engine != nullptr && app != nullptr && port != 0, "invalid persistent policy input");
    win(FwpmTransactionBegin0(engine, 0), "begin persistent WFP policy");
    try {
        FWPM_PROVIDER0 provider{};
        provider.providerKey = POLICY_PROVIDER_KEY;
        provider.displayData.name = const_cast<wchar_t*>(L"Nooir persistent path egress probe");
        provider.flags = FWPM_PROVIDER_FLAG_PERSISTENT;
        DWORD added = FwpmProviderAdd0(engine, &provider, nullptr);
        if (added != FWP_E_ALREADY_EXISTS) win(added, "add persistent WFP provider");

        FWPM_SUBLAYER0 sub{};
        sub.subLayerKey = POLICY_SUBLAYER_KEY;
        sub.displayData.name = const_cast<wchar_t*>(L"Nooir persistent path egress probe");
        sub.flags = FWPM_SUBLAYER_FLAG_PERSISTENT;
        sub.providerKey = const_cast<GUID*>(&POLICY_PROVIDER_KEY);
        sub.weight = 0xffff;
        added = FwpmSubLayerAdd0(engine, &sub, nullptr);
        if (added != FWP_E_ALREADY_EXISTS) win(added, "add persistent WFP sublayer");

        for (const auto& key : POLICY_FILTER_KEYS) delete_filter(engine, key);
        add_persistent_app_rules(engine, app, port, POLICY_FILTER_KEYS);
        if (helper) add_persistent_app_rules(engine, helper, port, POLICY_FILTER_KEYS + 4);
        win(FwpmTransactionCommit0(engine), "commit persistent WFP policy");
    } catch (...) {
        FwpmTransactionAbort0(engine);
        throw;
    }
}

static void install_persistent(Engine& engine, const std::wstring& executable, unsigned short port, const std::wstring& helper = L"") {
    FWPM_SESSION0 session{};
    session.txnWaitTimeoutInMSec = 10000; // Deliberately omit FWPM_SESSION_FLAG_DYNAMIC.
    win(FwpmEngineOpen0(nullptr, RPC_C_AUTHN_WINNT, nullptr, &session, &engine.value),
        "open persistent WFP engine");
    AppId app;
    win(FwpmGetAppIdFromFileName0(executable.c_str(), &app.value), "persistent path app ID");

    AppId helperId;
    if (!helper.empty()) win(FwpmGetAppIdFromFileName0(helper.c_str(), &helperId.value), "helper app ID");
    replace_persistent_policy(engine.value, app.value, helperId.value, port);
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
                  unsigned short denied, unsigned short ipv6, bool expectOpen = false) {
    // Ensure timeout cannot leave a running test process after policies close.
    Handle job{CreateJobObjectW(nullptr, nullptr)};
    require(job.value != nullptr, "create child job");
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION limit{};
    limit.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
    require(SetInformationJobObject(job.value, JobObjectExtendedLimitInformation, &limit, sizeof(limit)), "configure child job");
    std::wstring command = L"\"" + executable + L"\" " +
        (expectOpen ? L"--open-probe " : L"--probe ") + std::to_wstring(allowed)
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
// Separate CI-only native launch mode. All reviewed runtime executables and
// the copied JVM are filtered before the child is resumed; the unfiltered
// Java parent owns the gateway. This is not a complete hostile-code sandbox.
static std::wstring quoted(const std::wstring& value) {
    require(!value.empty() && value.find(L'"') == std::wstring::npos &&
        value.back() != L'\\', "invalid command argument");
    return L"\"" + value + L"\"";
}
static void cefWorker(unsigned short port, const wchar_t* javaArg, const wchar_t* runtimeArg,
                      const wchar_t* cpArg) {
    namespace fs = std::filesystem;
    wchar_t temp[MAX_PATH]{};
    DWORD len = GetEnvironmentVariableW(L"RUNNER_TEMP",temp,MAX_PATH);
    require(len > 0 && len < MAX_PATH, "runner temp");
    auto root = fs::canonical(temp);
    auto java = fs::canonical(javaArg);
    auto runtime = fs::canonical(runtimeArg);
    require(port >= 1024 && java == root / L"nooir-browser-worker-jdk" / L"bin" / L"java.exe"
        && runtime == root / L"nooir-verified-cef", "unexpected CI worker paths");
    require(fs::is_regular_file(java) && fs::is_regular_file(runtime / L"jcef_helper.exe"), "worker executable missing");
    std::vector<std::unique_ptr<Engine>> policies;
    auto protect = [&](const fs::path& executable) {
        auto engine = std::make_unique<Engine>();
        install(*engine,executable.wstring(),port);
        policies.push_back(std::move(engine));
    };
    protect(java);
    for (const auto& item : fs::recursive_directory_iterator(runtime)) {
        if (item.is_regular_file() && _wcsicmp(item.path().extension().c_str(), L".exe") == 0)
            protect(item.path());
    }
    require(policies.size() >= 2, "missing renderer executable policy");
    Handle job{CreateJobObjectW(nullptr,nullptr)};
    require(job.value != nullptr, "create worker job");
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION limit{};
    limit.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
    require(SetInformationJobObject(job.value,JobObjectExtendedLimitInformation,&limit,sizeof(limit)), "configure worker job");
    // Explicit handle allowlist. The parent supplies the short-lived proxy
    // credential through stdin; it cannot enter command-line or log output.
    Handle streams[3];
    DWORD ids[] = {STD_INPUT_HANDLE,STD_OUTPUT_HANDLE,STD_ERROR_HANDLE};
    HANDLE handles[3]{};
    for (int i=0;i<3;i++) {
        require(DuplicateHandle(GetCurrentProcess(),GetStdHandle(ids[i]),GetCurrentProcess(),
            &streams[i].value,0,TRUE,DUPLICATE_SAME_ACCESS), "duplicate worker stdio");
        handles[i]=streams[i].value;
    }
    SIZE_T bytes=0;
    InitializeProcThreadAttributeList(nullptr,1,0,&bytes);
    require(bytes > 0, "attribute list size");
    std::vector<unsigned char> memory(bytes);
    auto attributes = reinterpret_cast<LPPROC_THREAD_ATTRIBUTE_LIST>(memory.data());
    require(InitializeProcThreadAttributeList(attributes,1,0,&bytes), "initialize attributes");
    struct AttrCleanup { LPPROC_THREAD_ATTRIBUTE_LIST value; ~AttrCleanup(){DeleteProcThreadAttributeList(value);} } cleanup{attributes};
    require(UpdateProcThreadAttribute(attributes,0,PROC_THREAD_ATTRIBUTE_HANDLE_LIST,
        handles,sizeof(handles),nullptr,nullptr), "set stdio handle list");
    STARTUPINFOEXW si{}; si.StartupInfo.cb=sizeof(si);
    si.StartupInfo.dwFlags=STARTF_USESTDHANDLES;
    si.StartupInfo.hStdInput=handles[0];si.StartupInfo.hStdOutput=handles[1];si.StartupInfo.hStdError=handles[2];
    si.lpAttributeList=attributes;
    std::wstring command=quoted(java.wstring())+L" -cp "+quoted(cpArg)+
        L" nooir.webview.egress.SourceCefProxySmoke --worker "+quoted(runtime.wstring());
    PROCESS_INFORMATION pi{};
    require(CreateProcessW(java.c_str(),command.data(),nullptr,nullptr,TRUE,
        CREATE_SUSPENDED | EXTENDED_STARTUPINFO_PRESENT,nullptr,nullptr,&si.StartupInfo,&pi), "start confined CEF worker suspended");
    Handle process{pi.hProcess},thread{pi.hThread};
    if (!AssignProcessToJobObject(job.value,process.value)) {
        TerminateProcess(process.value,1);throw std::runtime_error("assign worker job");
    }
    std::printf("WFP: installed %zu executable policies before worker resume\n",policies.size());std::fflush(stdout);
    require(ResumeThread(thread.value) != static_cast<DWORD>(-1), "resume worker");
    require(WaitForSingleObject(process.value,110000) == WAIT_OBJECT_0, "worker deadline");
    DWORD code=1;
    require(GetExitCodeProcess(process.value,&code), "worker exit code");
    // Terminate any lingering native helpers before the dynamic filters lift.
    require(TerminateJobObject(job.value,0), "terminate remaining worker helpers");
    bool empty=false;
    for(int i=0;i<50;i++){
        JOBOBJECT_BASIC_ACCOUNTING_INFORMATION info{};
        require(QueryInformationJobObject(job.value,JobObjectBasicAccountingInformation,&info,sizeof(info),nullptr), "worker job accounting");
        if(info.ActiveProcesses==0){empty=true;break;}
        Sleep(100);
    }
    require(empty && code==0, "worker termination or acceptance failed");
    std::puts("PASS: native worker job empty before WFP policy cleanup");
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
        if (argc == 5 && std::wstring(argv[1]) == L"--open-probe") {
            auto allowed=static_cast<unsigned short>(_wtoi(argv[2]));
            auto denied=static_cast<unsigned short>(_wtoi(argv[3]));
            auto ipv6=static_cast<unsigned short>(_wtoi(argv[4]));
            require(probe4("127.0.0.1",allowed)==0 && probe4("127.0.0.1",denied)==0 &&
                probe4("127.0.0.2",allowed)==0, "persistent policy cleanup IPv4");
            sockaddr_in6 addr{}; addr.sin6_family=AF_INET6; addr.sin6_addr=in6addr_loopback; addr.sin6_port=htons(ipv6);
            require(probe_connect(AF_INET6,reinterpret_cast<sockaddr*>(&addr),sizeof(addr))==0,
                "persistent policy cleanup IPv6");
            return 0;
        }
        if (argc == 6 && std::wstring(argv[1]) == L"--cef-worker") {
            cefWorker(static_cast<unsigned short>(_wtoi(argv[2])),argv[3],argv[4],argv[5]);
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
        const std::wstring helperPath = path + L".helper.exe";
        if (!CopyFileW(self,helperPath.c_str(),TRUE)) { DeleteFileW(path.c_str()); throw std::runtime_error("copy helper probe"); }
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
            engine.close();
            require(probe4("127.0.0.1",denied)==0, "dynamic policy survived owner close");
            cleanup_persistent();
            Engine persistent;
            install_persistent(persistent,path,allowed,helperPath);
            persistent.close();
            child(path,allowed,denied,ntohs(addr.sin6_port));
            child(helperPath,allowed,denied,ntohs(addr.sin6_port));
            cleanup_persistent();
            child(path,allowed,denied,ntohs(addr.sin6_port),true);
            child(helperPath,allowed,denied,ntohs(addr.sin6_port),true);
            std::puts("PASS: persistent WFP path policy survived owner close and was removed cleanly");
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
        } catch (...) { DeleteFileW(helperPath.c_str()); DeleteFileW(path.c_str()); throw; }
        require(DeleteFileW(helperPath.c_str()), "remove helper probe");
        require(DeleteFileW(path.c_str()), "remove copied probe");
        WSACleanup();
        std::puts("PASS: disposable dynamic and persistent WFP policies; unaffected parent");
        return 0;
    } catch (const std::exception& e) {
        std::fprintf(stderr, "WFP probe failed: %s\n", e.what()); return 1;
    }
}
