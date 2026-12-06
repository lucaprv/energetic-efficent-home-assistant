# Third-party notices

## ha-solarman

Parts of this project are derived from [ha-solarman](https://github.com/davidrapan/ha-solarman):

- `custom_components/fortis/pyfortis/solarman.py` – Solarman V5 frame layout and logger quirks
  (acknowledging unsolicited frames, short error frames, "double CRC" responses) adapted from `pysolarman`.
- `custom_components/fortis/profiles/afore_hybrid_1p.yaml` – the YAML profile approach and the cross-check
  against `inverter_definitions/afore_hybrid.yaml`.

```
MIT License

Copyright © 2024 David Rapan <david@rapan.cz> and Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation
the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of
the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO
THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
