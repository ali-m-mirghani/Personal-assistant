for m in /sdcard/Download/test1/Qwen3-0.6B-Q4_K_M.gguf \
         ~/models/Qwen3.5-0.8B-Q4_K_M.gguf \
         ~/models/gemma-3-1b-it-Q4_K_M.gguf; do
  n=$(basename "$m" .gguf)
  echo "=== START $n $(date)"
  python -u eval/two_step.py --gguf "$m" >> "report_$n.txt" 2>&1
  echo "=== END $n code=$? $(date)"
  cp two_step_server.log "server_$n.log"
done
echo "=== ALL DONE"
