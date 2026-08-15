#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0

import pathlib
import subprocess
import tempfile
import textwrap
import unittest


ROOT = pathlib.Path(__file__).parents[1]
CLIENT = ROOT / "app/src/main/java/io/chaldeaprjkt/gamespace/performance/PerformancePolicyClient.java"
PERSISTENCE = ROOT / "app/src/main/java/io/chaldeaprjkt/gamespace/performance/PerformanceProfilePersistence.java"


class PerformancePolicyClientTest(unittest.TestCase):
    def test_subscribe_gating_events_and_release_identity(self):
        harness = textwrap.dedent(
            """
            package io.chaldeaprjkt.gamespace.performance;

            import java.util.ArrayList;
            import java.util.List;
            import lineageos.performance.*;

            public final class PerformancePolicyClientHarness {
                private static final class FakeOwner implements PerformancePolicyClient.Owner {
                    final List<String> calls = new ArrayList<>();
                    PerformancePolicyClient.StateListener listener;
                    PerformanceCapability capability = new PerformanceCapability(
                            PerformanceCapability.GAME_PROFILE, true, true, true,
                            new int[] { PerformanceProfile.PERFORMANCE, 99, PerformanceProfile.STANDARD });
                    PerformanceState state = state(PerformanceProfile.STANDARD,
                            PerformanceProfile.STANDARD, PerformanceState.REASON_RESTORED, 4, "", 1);
                    int result = PerformanceRequestResult.APPLIED;
                    PerformanceRequest lastRequest;
                    long releasedGeneration;
                    String releasedCorrelation;

                    @Override public long getGeneration() { return 4; }
                    @Override public PerformanceCapability getCapability(int capabilityId) {
                        return capability;
                    }
                    @Override public PerformanceState getState(int capabilityId) { return state; }
                    @Override public boolean subscribe(PerformancePolicyClient.StateListener value) {
                        calls.add("subscribe");
                        listener = value;
                        value.onStateChanged(state);
                        return true;
                    }
                    @Override public boolean unsubscribe() { calls.add("unsubscribe"); return true; }
                    @Override public PerformanceRequestResult acquire(PerformanceRequest request) {
                        calls.add("acquire");
                        lastRequest = request;
                        return new PerformanceRequestResult(result, state);
                    }
                    @Override public PerformanceRequestResult update(PerformanceRequest request) {
                        calls.add("update");
                        lastRequest = request;
                        return new PerformanceRequestResult(result, state);
                    }
                    @Override public PerformanceRequestResult release(long generation, String correlation) {
                        calls.add("release");
                        releasedGeneration = generation;
                        releasedCorrelation = correlation;
                        return new PerformanceRequestResult(result, state);
                    }
                    void emit(PerformanceState value) { state = value; listener.onStateChanged(value); }
                }

                public static void main(String[] args) {
                    FakeOwner owner = new FakeOwner();
                    PerformancePolicyClient client = new PerformancePolicyClient(
                            owner, 10, "io.chaldeaprjkt.gamespace", target -> "game:" + target);
                    List<PerformancePolicyClient.Snapshot> events = new ArrayList<>();
                    client.addListener(events::add);

                    check(client.getSnapshot().isVisible());
                    check(client.getSnapshot().getSupportedProfiles().length == 2);
                    check(client.getSnapshot().getSupportedProfiles()[0]
                            == PerformanceProfile.PERFORMANCE);
                    check(client.startLease("org.example.game", PerformanceProfile.PERFORMANCE));
                    check(owner.calls.get(0).equals("subscribe"));
                    check(owner.calls.get(1).equals("acquire"));
                    check(owner.lastRequest.getPackageName().equals("io.chaldeaprjkt.gamespace"));
                    check(owner.lastRequest.getGeneration() == 4);
                    check(owner.lastRequest.getCorrelationId().equals("game:org.example.game"));

                    PerformanceState applied = state(PerformanceProfile.PERFORMANCE,
                            PerformanceProfile.PERFORMANCE, PerformanceState.REASON_APPLIED,
                            4, "game:org.example.game", 2);
                    owner.emit(applied);
                    check(client.getSnapshot().getRequestedProfile()
                            == PerformanceProfile.PERFORMANCE);
                    check(client.getSnapshot().getEffectiveProfile()
                            == PerformanceProfile.PERFORMANCE);
                    check(client.getSnapshot().getReason() == PerformanceState.REASON_APPLIED);

                    owner.result = PerformanceRequestResult.BACKEND_UNAVAILABLE;
                    owner.state = applied;
                    check(!client.updateProfile(PerformanceProfile.STANDARD));
                    check(client.getSnapshot().getEffectiveProfile()
                            == PerformanceProfile.PERFORMANCE); // no optimistic local state
                    check(client.getSnapshot().getResultStatus()
                            == PerformanceRequestResult.BACKEND_UNAVAILABLE);
                    check(!client.updateProfile(99));
                    check(owner.calls.stream().filter("update"::equals).count() == 1);

                    check(!client.closeLease());
                    check(owner.releasedGeneration == 4);
                    check(owner.releasedCorrelation.equals("game:org.example.game"));
                    check(owner.calls.get(owner.calls.size() - 2).equals("release"));
                    check(owner.calls.get(owner.calls.size() - 1).equals("unsubscribe"));

                    FakeOwner absent = new FakeOwner();
                    absent.capability = new PerformanceCapability(
                            PerformanceCapability.GAME_PROFILE, false, false, false, new int[0]);
                    PerformancePolicyClient hidden = new PerformancePolicyClient(
                            absent, 10, "io.chaldeaprjkt.gamespace", target -> "unused");
                    check(!hidden.getSnapshot().isVisible());
                    check(!hidden.startLease("org.example.game", PerformanceProfile.PERFORMANCE));
                    check(absent.calls.isEmpty());

                    check(PerformanceProfilePersistence.decode("1")
                            == PerformanceProfile.STANDARD);
                    check(PerformanceProfilePersistence.decode("2")
                            == PerformanceProfile.PERFORMANCE);
                    check(PerformanceProfilePersistence.decode("3")
                            == PerformanceProfile.BATTERY);
                    check(PerformanceProfilePersistence.decode("99") == null);
                    check(PerformanceProfilePersistence.decode("v2:99") == null);
                    check(PerformanceProfilePersistence.encode(PerformanceProfile.BATTERY)
                            .equals("v2:2"));
                }

                private static PerformanceState state(int requested, int effective, int reason,
                        long generation, String correlation, long revision) {
                    return new PerformanceState(PerformanceCapability.GAME_PROFILE, requested,
                            effective, reason, generation, correlation, revision);
                }

                private static void check(boolean condition) {
                    if (!condition) throw new AssertionError();
                }
            }
            """
        )
        stubs = {
            "lineageos/performance/PerformanceProfile.java": """
                package lineageos.performance;
                public final class PerformanceProfile {
                    public static final int UNAVAILABLE=-1, STANDARD=0, PERFORMANCE=1, BATTERY=2;
                }
            """,
            "lineageos/performance/PerformanceCapability.java": """
                package lineageos.performance;
                public final class PerformanceCapability {
                    public static final int GAME_PROFILE=1;
                    private final int id; private final boolean r,w,x; private final int[] profiles;
                    public PerformanceCapability(int id, boolean r, boolean w, boolean x, int[] p) {
                        this.id=id; this.r=r; this.w=w; this.x=x; profiles=p.clone();
                    }
                    public int getCapability(){return id;} public boolean isReadable(){return r;}
                    public boolean isWritable(){return w;} public boolean isRestorable(){return x;}
                    public int[] getSupportedProfiles(){return profiles.clone();}
                }
            """,
            "lineageos/performance/PerformanceState.java": """
                package lineageos.performance;
                public final class PerformanceState {
                    public static final int REASON_UNAVAILABLE=0, REASON_APPLIED=1,
                        REASON_RESTORED=2, REASON_BACKEND_UNAVAILABLE=3, REASON_UNSUPPORTED=4;
                    private final int c,r,e,why; private final long g,v; private final String id;
                    public PerformanceState(int c,int r,int e,int why,long g,String id,long v){
                        this.c=c;this.r=r;this.e=e;this.why=why;this.g=g;this.id=id;this.v=v;}
                    public int getCapability(){return c;} public int getRequestedProfile(){return r;}
                    public int getEffectiveProfile(){return e;} public int getReason(){return why;}
                    public long getGeneration(){return g;} public String getCorrelationId(){return id;}
                    public long getRevision(){return v;}
                }
            """,
            "lineageos/performance/PerformanceRequest.java": """
                package lineageos.performance;
                public final class PerformanceRequest {
                    private final int u,c,p; private final String n,id; private final long g;
                    public PerformanceRequest(int u,String n,int c,int p,long g,String id){
                        this.u=u;this.n=n;this.c=c;this.p=p;this.g=g;this.id=id;}
                    public int getUserId(){return u;} public String getPackageName(){return n;}
                    public int getCapability(){return c;} public int getProfile(){return p;}
                    public long getGeneration(){return g;} public String getCorrelationId(){return id;}
                }
            """,
            "lineageos/performance/PerformanceRequestResult.java": """
                package lineageos.performance;
                public final class PerformanceRequestResult {
                    public static final int APPLIED=0, UNSUPPORTED_CAPABILITY=1,
                        UNSUPPORTED_PROFILE=2, STALE_GENERATION=3, BACKEND_UNAVAILABLE=4,
                        LISTENER_REQUIRED=5, NO_LEASE=6, OWNER_MISMATCH=7;
                    private final int status; private final PerformanceState state;
                    public PerformanceRequestResult(int status, PerformanceState state){
                        this.status=status;this.state=state;}
                    public int getStatus(){return status;} public PerformanceState getState(){return state;}
                }
            """,
        }
        with tempfile.TemporaryDirectory() as directory:
            root = pathlib.Path(directory)
            sources = []
            for relative, body in stubs.items():
                path = root / relative
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(textwrap.dedent(body), encoding="utf-8")
                sources.append(path)
            package = root / "io/chaldeaprjkt/gamespace/performance"
            package.mkdir(parents=True)
            java = package / "PerformancePolicyClientHarness.java"
            java.write_text(harness, encoding="utf-8")
            sources.extend((CLIENT, PERSISTENCE, java))
            compiled = subprocess.run(
                ["javac", "-d", directory, *(str(path) for path in sources)],
                capture_output=True, text=True,
            )
            self.assertEqual(0, compiled.returncode, compiled.stderr)
            result = subprocess.run(
                ["java", "-cp", directory,
                 "io.chaldeaprjkt.gamespace.performance.PerformancePolicyClientHarness"],
                capture_output=True, text=True,
            )
            self.assertEqual(0, result.returncode, result.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
