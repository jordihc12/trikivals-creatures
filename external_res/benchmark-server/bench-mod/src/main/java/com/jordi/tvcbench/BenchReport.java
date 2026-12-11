package com.jordi.tvcbench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Output of one measured scenario:
 * - <base>-frames.csv  every frame: frame, t_ms (end of frame since start), frame_ms, client_tick_ms
 * - <base>-seconds.csv one row per second: fps, entities, integrated-server tick times, heap, mount position
 * - summary.csv        one row per scenario (quick look; the real analysis is analyze_client.py)
 * Lines starting with '#' are the header (key=value).
 */
public final class BenchReport {
	private BenchReport() {}

	public static void write(BenchConfig cfg, Scenarios.Scenario sc, Map<String, String> header, List<BenchRunner.SampleView> samples,
			float[] serverTicks, String base, Consumer<String> log) {
		try {
			Files.createDirectories(cfg.outDir);
			int n = FrameRecorder.frames();
			long t0 = FrameRecorder.armedAt();

			try (BufferedWriter w = Files.newBufferedWriter(cfg.outDir.resolve(base + "-frames.csv"), StandardCharsets.UTF_8)) {
				writeHeader(w, header);
				w.write("frame,t_ms,frame_ms,client_tick_ms\n");
				StringBuilder sb = new StringBuilder(64);
				for (int i = 0; i < n; i++) {
					sb.setLength(0);
					sb.append(i).append(',')
							.append(fmt((FrameRecorder.frameEndNanos(i) - t0) / 1e6)).append(',')
							.append(fmt(FrameRecorder.frameMs(i))).append(',')
							.append(fmt(FrameRecorder.tickMs(i))).append('\n');
					w.write(sb.toString());
				}
			}

			try (BufferedWriter w = Files.newBufferedWriter(cfg.outDir.resolve(base + "-seconds.csv"), StandardCharsets.UTF_8)) {
				writeHeader(w, header);
				w.write("second,t_s,frames,fps,target_entities,client_entities,rendered_entities,server_ticks,server_tick_avg_ms,"
						+ "server_tick_max_ms,heap_used_mb,paused,riding,mount_x,mount_z,mount_speed_bps,prey_hurt,projectiles\n");
				int fi = 0;
				for (int s = 1; s < samples.size(); s++) {
					BenchRunner.SampleView a = samples.get(s - 1);
					BenchRunner.SampleView b = samples.get(s);
					long endNs = t0 + (long) (b.t() * 1e9);
					int frames = 0;
					double frameSum = 0;
					while (fi < n && FrameRecorder.frameEndNanos(fi) <= endNs) {
						frames++;
						frameSum += FrameRecorder.frameMs(fi);
						fi++;
					}
					int st0 = Math.min(a.serverTickIndex(), serverTicks.length);
					int st1 = Math.min(b.serverTickIndex(), serverTicks.length);
					double stSum = 0;
					double stMax = 0;
					for (int i = st0; i < st1; i++) {
						stSum += serverTicks[i];
						stMax = Math.max(stMax, serverTicks[i]);
					}
					int st = st1 - st0;
					double dt = b.t() - a.t();
					double speed = Double.NaN;
					if (a.riding() && b.riding() && dt > 0) {
						speed = Math.hypot(b.mountX() - a.mountX(), b.mountZ() - a.mountZ()) / dt;
					}
					w.write(String.join(",", "" + s, fmt(b.t()), "" + frames, fmt(frames > 0 ? frames * 1000.0 / frameSum : 0),
							"" + b.targetEntities(), "" + b.clientEntities(), "" + b.renderedEntities(), "" + st,
							fmt(st > 0 ? stSum / st : Double.NaN), fmt(stMax), "" + b.heapUsedMb(), "" + b.paused(), "" + b.riding(),
							fmt(b.mountX()), fmt(b.mountZ()), fmt(speed), "" + b.preyHurt(), "" + b.projectiles()) + "\n");
				}
			}

			// quick summary
			float[] ft = new float[n];
			double sum = 0;
			double tickSum = 0;
			int over33 = 0;
			int over50 = 0;
			for (int i = 0; i < n; i++) {
				ft[i] = FrameRecorder.frameMs(i);
				sum += ft[i];
				tickSum += FrameRecorder.tickMs(i);
				if (ft[i] > 33.4f) {
					over33++;
				}
				if (ft[i] > 50f) {
					over50++;
				}
			}
			float[] sorted = ft.clone();
			Arrays.sort(sorted);
			double avgFps = n > 0 ? n * 1000.0 / sum : 0;
			double median = pct(sorted, 0.5);
			double p99 = pct(sorted, 0.99);
			double p999 = pct(sorted, 0.999);
			double low1 = lowFps(sorted, 0.01);
			double low01 = lowFps(sorted, 0.001);
			double max = n > 0 ? sorted[n - 1] : 0;
			float[] st = serverTicks.clone();
			Arrays.sort(st);
			double stMean = 0;
			for (float v : st) {
				stMean += v;
			}
			stMean = st.length > 0 ? stMean / st.length : Double.NaN;
			int paused = 0;
			double entSum = 0;
			double rendSum = 0;
			for (BenchRunner.SampleView s : samples) {
				if (s.paused()) {
					paused++;
				}
				entSum += s.targetEntities();
				rendSum += s.renderedEntities();
			}
			int ns = Math.max(1, samples.size());
			int preyHurtEnd = samples.isEmpty() ? -1 : samples.get(samples.size() - 1).preyHurt();
			int projMax = -1;
			for (BenchRunner.SampleView s : samples) {
				projMax = Math.max(projMax, s.projectiles());
			}

			Path summary = cfg.outDir.resolve("summary.csv");
			boolean fresh = !Files.exists(summary);
			try (BufferedWriter w = Files.newBufferedWriter(summary, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
					StandardOpenOption.APPEND)) {
				if (fresh) {
					w.write("build,rep,scenario,frames,avg_fps,median_ms,p99_ms,p999_ms,low1_fps,low01_fps,max_ms,over33,over50,"
							+ "client_tick_ms_per_frame,server_tick_mean_ms,server_tick_p95_ms,target_entities,rendered_entities,"
							+ "paused_samples,prey_hurt_end,projectiles_max,gpu,framebuffer\n");
				}
				w.write(String.join(",", csv(header.getOrDefault("build", "")), csv(header.getOrDefault("rep", "")), sc.name(), "" + n,
						fmt(avgFps), fmt(median), fmt(p99), fmt(p999), fmt(low1), fmt(low01), fmt(max), "" + over33, "" + over50,
						fmt(n > 0 ? tickSum / n : 0), fmt(stMean), fmt(st.length > 0 ? pct(st, 0.95) : Double.NaN),
						fmt(entSum / ns), fmt(rendSum / ns), "" + paused, "" + preyHurtEnd, "" + projMax,
						csv(header.getOrDefault("gpu_renderer", "")),
						header.getOrDefault("framebuffer", "")) + "\n");
			}
			log.accept(String.format(Locale.ROOT,
					"RESULT %s: %d frames, avg %.1f fps, median %.2f ms, p99 %.2f ms, 1%% low %.1f fps, max %.1f ms, "
							+ ">33ms %d, client tick %.3f ms/frame, server tick %.2f ms, entities %.0f, paused samples %d%s",
					sc.name(), n, avgFps, median, p99, low1, max, over33, n > 0 ? tickSum / n : 0, stMean, entSum / ns, paused,
					sc.isHunt() ? ", prey hurt " + preyHurtEnd + ", projectiles max " + projMax : ""));
		} catch (IOException e) {
			log.accept("cannot write results: " + e);
		}
	}

	private static void writeHeader(BufferedWriter w, Map<String, String> header) throws IOException {
		for (Map.Entry<String, String> e : header.entrySet()) {
			w.write("# " + e.getKey() + "=" + String.valueOf(e.getValue()).replace('\n', ' ').replace('\r', ' ') + "\n");
		}
	}

	private static double pct(float[] sorted, double q) {
		if (sorted.length == 0) {
			return Double.NaN;
		}
		int i = (int) Math.min(sorted.length - 1, Math.max(0, Math.ceil(q * sorted.length) - 1));
		return sorted[i];
	}

	/** "x% low": average FPS over the slowest x% of frames. */
	private static double lowFps(float[] sorted, double frac) {
		int n = sorted.length;
		if (n == 0) {
			return Double.NaN;
		}
		int k = Math.max(1, (int) Math.round(n * frac));
		double s = 0;
		for (int i = n - k; i < n; i++) {
			s += sorted[i];
		}
		return k * 1000.0 / s;
	}

	private static String fmt(double v) {
		if (Double.isNaN(v)) {
			return "";
		}
		return String.format(Locale.ROOT, "%.3f", v);
	}

	private static String csv(String s) {
		if (s == null) {
			return "";
		}
		return s.contains(",") || s.contains("\"") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
	}
}
