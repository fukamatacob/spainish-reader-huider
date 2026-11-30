# Pinned model-card evidence — ikhou/dict-xs

**Revision:** `6313038489e2352c27323383ad3211a58cf174b0`
**README SHA-256:** `cf2129a23d3cb7fedd3bd696aa4dfa9b955aa51aa8a4d551a501e2a4e998abf4`
**URL:** https://huggingface.co/ikhou/dict-xs/raw/6313038489e2352c27323383ad3211a58cf174b0/README.md

## Delimiter and example

The pinned card uses `【】`:

```text
Context: Il habite dans une petite 【maison】 près de la mer.
```

The card contains no `〖〗` in the example.

## Reference code

```python
inputs = tokenizer.apply_chat_template(
    messages,
    add_generation_prompt=True,
    return_tensors="pt"
).to(model.device)

outputs = model.generate(
    inputs,
    max_new_tokens=50,
    temperature=0.3,
    do_sample=True,
    top_p=0.9
)

response = tokenizer.decode(outputs[0][inputs.shape[1]:], skip_special_tokens=True)
print(response)  # Output: "nf. house, home"
```

The card does not pass `enable_thinking=False`. It loads the model with `torch_dtype="bfloat16"` and `device_map="auto"`.

## Observed reference run deviation

Our Phase A run used CPU float32 and a fixed seed `20261130`; the card specifies neither CPU float32 nor a seed. Raw output was `<think>\n\n</think>\n\nnf. maj, maomba`, not the illustrative `nf. house, home`.
